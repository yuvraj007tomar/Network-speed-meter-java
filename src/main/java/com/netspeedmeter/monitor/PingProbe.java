package com.netspeedmeter.monitor;

import com.netspeedmeter.model.PingResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PingProbe implements PingClient {

    private static final Pattern TIME_PATTERN = Pattern.compile("time[=<]\\s*(\\d+)\\s*ms", Pattern.CASE_INSENSITIVE);

    private static final Pattern HOST_PATTERN = Pattern.compile("^[A-Za-z0-9.-]{1,253}$");

    @Override
    public PingResult ping(String host) {
        String target = (host == null || host.isBlank()) ? "8.8.8.8" : host.trim();
        if (!HOST_PATTERN.matcher(target).matches()) {
            return new PingResult(target, false, null, "Invalid ping host");
        }
        Process process = null;
        Path outputFile = null;
        try {
            ProcessBuilder builder = new ProcessBuilder("ping.exe", "-n", "1", "-w", "2000", target);
            builder.redirectErrorStream(true);
            outputFile = Files.createTempFile("netspeed-ping-", ".txt");
            builder.redirectOutput(outputFile.toFile());
            process = builder.start();
            boolean finished = process.waitFor(6, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(2, TimeUnit.SECONDS);
                return new PingResult(target, false, null, "Ping timed out waiting for Windows ping.exe");
            }
            String output = Files.readString(outputFile, StandardCharsets.UTF_8);
            return parseOutput(target, output);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new PingResult(target, false, null, "Ping interrupted");
        } catch (Exception ex) {
            return new PingResult(target, false, null, "Ping failed: " + ex.getMessage());
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            if (outputFile != null) {
                try {
                    Files.deleteIfExists(outputFile);
                } catch (java.io.IOException ignored) {
                    // A temporary ping transcript is best-effort cleanup only.
                }
            }
        }
    }

    static PingResult parseOutput(String target, String text) {
        Matcher matcher = TIME_PATTERN.matcher(text);
        if (matcher.find()) {
            int latency = Integer.parseInt(matcher.group(1));
            return new PingResult(target, true, latency, "Reply from " + target);
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        if (normalized.contains("destination host unreachable")) {
            return new PingResult(target, false, null, "Destination host unreachable");
        }
        if (normalized.contains("request timed out") || normalized.contains("100% loss")) {
            return new PingResult(target, false, null, "Request timed out");
        }
        return new PingResult(target, false, null, "No reply from " + target);
    }
}
