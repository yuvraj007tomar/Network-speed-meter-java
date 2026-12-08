package com.netspeedmeter.monitor;

import com.netspeedmeter.model.AdapterInfo;
import com.netspeedmeter.model.SpeedSample;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Reads real Windows NIC byte counters via Get-NetAdapterStatistics.
 * Speeds are computed from successive samples, not invented values.
 */
public final class WindowsNetworkSampler implements NetworkSampler {

    private static final Duration PROCESS_TIMEOUT = Duration.ofSeconds(12);

    private Path statsScript;
    private Path infoScript;
    private Map<String, AdapterCounters> previousCounters = Map.of();
    private Instant previousInstant;
    private volatile Map<String, AdapterInfo> adapterDetails = Map.of();

    @Override
    public synchronized SpeedSample sample() throws Exception {
        Instant now = Instant.now();
        Map<String, AdapterCounters> counters = readCounters();
        if (counters.isEmpty()) {
            previousCounters = Map.of();
            previousInstant = now;
            return new SpeedSample(now, 0, 0, AdapterInfo.empty(), List.of(), "No network adapters reported byte counters.");
        }

        double downloadMbps = 0;
        double uploadMbps = 0;
        String busiestName = counters.keySet().iterator().next();
        long busiestDelta = -1;
        String warning = null;

        if (previousInstant != null && !previousCounters.isEmpty()) {
            double seconds = Math.max(0.05, Duration.between(previousInstant, now).toMillis() / 1000.0);
            for (Map.Entry<String, AdapterCounters> entry : counters.entrySet()) {
                String name = entry.getKey();
                AdapterCounters current = entry.getValue();
                AdapterCounters previous = previousCounters.get(name);
                if (previous == null) {
                    continue;
                }
                long rxDelta = Math.max(0L, current.receivedBytes() - previous.receivedBytes());
                long txDelta = Math.max(0L, current.sentBytes() - previous.sentBytes());
                downloadMbps += bytesToMbps(rxDelta, seconds);
                uploadMbps += bytesToMbps(txDelta, seconds);
                long totalDelta = rxDelta > Long.MAX_VALUE - txDelta ? Long.MAX_VALUE : rxDelta + txDelta;
                if (totalDelta > busiestDelta) {
                    busiestDelta = totalDelta;
                    busiestName = name;
                }
            }
        } else {
            warning = "Calibrating first sample from Windows interface counters…";
        }

        List<AdapterInfo> adapters = new ArrayList<>();
        for (Map.Entry<String, AdapterCounters> entry : counters.entrySet()) {
            AdapterCounters current = entry.getValue();
            adapters.add(merge(entry.getKey(), current.receivedBytes(), current.sentBytes()));
        }

        previousCounters = Map.copyOf(counters);
        previousInstant = now;
        AdapterCounters activeCounters = counters.get(busiestName);
        AdapterInfo active = merge(busiestName, activeCounters.receivedBytes(), activeCounters.sentBytes());
        return new SpeedSample(now, downloadMbps, uploadMbps, active, List.copyOf(adapters), warning);
    }

    @Override
    public void refreshAdapterDetails() throws Exception {
        Map<String, AdapterInfo> details = new LinkedHashMap<>();
        for (String line : runScript(infoScript(), "adapter-info.ps1")) {
            if (!line.startsWith("NIC|")) {
                continue;
            }
            String[] parts = line.split("\\|", -1);
            if (parts.length < 8) {
                continue;
            }
            details.put(parts[1], new AdapterInfo(
                    parts[1],
                    parts[2],
                    parts[3],
                    parts[4],
                    parts[5],
                    parseIntSafe(parts[6]),
                    parts[7],
                    0L,
                    0L
            ));
        }
        adapterDetails = Map.copyOf(details);
    }

    @Override
    public synchronized void reset() {
        previousCounters = Map.of();
        previousInstant = null;
    }

    private AdapterInfo merge(String name, long rx, long tx) {
        AdapterInfo detail = adapterDetails.get(name);
        if (detail == null) {
            return new AdapterInfo(name, "Windows network adapter", "—", "—", "Up", -1, "—", rx, tx);
        }
        return new AdapterInfo(
                detail.name(),
                detail.description(),
                detail.macAddress(),
                detail.linkSpeed(),
                detail.status(),
                detail.interfaceIndex(),
                detail.ipv4(),
                rx,
                tx
        );
    }

    static double bytesToMbps(long byteDelta, double seconds) {
        if (byteDelta < 0 || !Double.isFinite(seconds) || seconds <= 0) {
            throw new IllegalArgumentException("byteDelta and elapsed seconds must be non-negative and finite");
        }
        return (byteDelta * 8.0) / seconds / 1_000_000.0;
    }

    private Map<String, AdapterCounters> readCounters() throws Exception {
        Map<String, AdapterCounters> counters = new LinkedHashMap<>();
        for (String line : runScript(statsScript(), "adapter-stats.ps1")) {
            if (!line.startsWith("STAT|")) {
                continue;
            }
            String[] parts = line.split("\\|", -1);
            if (parts.length < 4) {
                continue;
            }
            counters.put(parts[1], new AdapterCounters(parseLongSafe(parts[2]), parseLongSafe(parts[3])));
        }
        return counters;
    }

    private List<String> runScript(Path script, String label) throws Exception {
        Path outputFile = Files.createTempFile("netspeed-output-", ".txt");
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(
                    "powershell.exe",
                    "-NoProfile",
                    "-NonInteractive",
                    "-ExecutionPolicy", "Bypass",
                    "-File",
                    script.toAbsolutePath().toString()
            );
            builder.redirectErrorStream(true);
            builder.redirectOutput(outputFile.toFile());
            process = builder.start();
            if (!process.waitFor(PROCESS_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor(2, TimeUnit.SECONDS);
                throw new IllegalStateException("Timed out running " + label);
            }
            List<String> lines = Files.readAllLines(outputFile, StandardCharsets.UTF_8).stream()
                    .map(String::trim)
                    .filter(line -> !line.isBlank())
                    .toList();
            if (process.exitValue() != 0) {
                throw new IllegalStateException(label + " failed: " + String.join(" ", lines));
            }
            return lines;
        } catch (InterruptedException ex) {
            if (process != null) {
                process.destroyForcibly();
            }
            Thread.currentThread().interrupt();
            throw ex;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            Files.deleteIfExists(outputFile);
        }
    }

    private Path statsScript() throws Exception {
        if (statsScript == null || !Files.isRegularFile(statsScript)) {
            statsScript = materialize("/scripts/adapter-stats.ps1", "netspeed-adapter-stats");
        }
        return statsScript;
    }

    private Path infoScript() throws Exception {
        if (infoScript == null || !Files.isRegularFile(infoScript)) {
            infoScript = materialize("/scripts/adapter-info.ps1", "netspeed-adapter-info");
        }
        return infoScript;
    }

    private static Path materialize(String resource, String prefix) throws Exception {
        try (InputStream input = WindowsNetworkSampler.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IllegalStateException("Missing classpath resource " + resource);
            }
            Path temp = Files.createTempFile(prefix, ".ps1");
            temp.toFile().deleteOnExit();
            Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
            return temp;
        }
    }

    private static int parseIntSafe(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static long parseLongSafe(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private record AdapterCounters(long receivedBytes, long sentBytes) {
        private AdapterCounters {
            if (receivedBytes < 0 || sentBytes < 0) {
                throw new IllegalArgumentException("Network byte counters cannot be negative");
            }
        }
    }

    public static String formatMbps(double mbps) {
        if (mbps < 0.01) {
            return "0.00";
        }
        if (mbps < 10) {
            return String.format(Locale.US, "%.2f", mbps);
        }
        if (mbps < 100) {
            return String.format(Locale.US, "%.1f", mbps);
        }
        return String.format(Locale.US, "%.0f", mbps);
    }
}
