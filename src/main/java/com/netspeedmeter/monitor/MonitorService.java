package com.netspeedmeter.monitor;

import com.netspeedmeter.database.DatabaseManager;
import com.netspeedmeter.database.SpeedSampleRepository;
import com.netspeedmeter.model.PingResult;
import com.netspeedmeter.model.SpeedHistoryEntry;
import com.netspeedmeter.model.SpeedSample;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class MonitorService implements AutoCloseable {

    private static final long HISTORY_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(5);

    private final NetworkSampler sampler;
    private final PingClient pingProbe;
    private final SpeedSampleRepository historyRepository;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private long lastHistorySaveNanos;

    private ScheduledExecutorService executor;
    private ScheduledFuture<?> speedTask;
    private ScheduledFuture<?> pingTask;
    private ScheduledFuture<?> adapterTask;
    private volatile String pingHost = "8.8.8.8";

    private volatile Consumer<SpeedSample> speedListener = sample -> { };
    private volatile Consumer<PingResult> pingListener = result -> { };
    private volatile Consumer<String> errorListener = message -> { };

    public MonitorService() {
        this(new WindowsNetworkSampler(), new PingProbe(),
                new SpeedSampleRepository(new DatabaseManager()));
    }

    public MonitorService(NetworkSampler sampler, PingClient pingProbe,
                          SpeedSampleRepository historyRepository) {
        this.sampler = Objects.requireNonNull(sampler, "sampler");
        this.pingProbe = Objects.requireNonNull(pingProbe, "pingProbe");
        this.historyRepository = Objects.requireNonNull(historyRepository, "historyRepository");
    }

    public void setSpeedListener(Consumer<SpeedSample> speedListener) {
        this.speedListener = Objects.requireNonNull(speedListener);
    }

    public void setPingListener(Consumer<PingResult> pingListener) {
        this.pingListener = Objects.requireNonNull(pingListener);
    }

    public void setErrorListener(Consumer<String> errorListener) {
        this.errorListener = Objects.requireNonNull(errorListener);
    }

    public void setPingHost(String pingHost) {
        this.pingHost = pingHost == null || pingHost.isBlank() ? "8.8.8.8" : pingHost.trim();
    }

    public boolean isRunning() {
        return running.get();
    }

    public synchronized void start() {
        if (closed.get()) {
            throw new IllegalStateException("A closed monitor service cannot be restarted");
        }
        if (running.get()) {
            return;
        }
        sampler.reset();
        lastHistorySaveNanos = 0L;
        executor = Executors.newScheduledThreadPool(3, daemonFactory());
        running.set(true);
        speedTask = executor.scheduleWithFixedDelay(this::sampleSpeeds, 0, 400, TimeUnit.MILLISECONDS);
        pingTask = executor.scheduleWithFixedDelay(this::samplePing, 200, 2500, TimeUnit.MILLISECONDS);
        adapterTask = executor.scheduleWithFixedDelay(this::refreshAdapters, 0, 8, TimeUnit.SECONDS);
    }

    public synchronized void stop() {
        running.set(false);
        cancel(speedTask);
        cancel(pingTask);
        cancel(adapterTask);
        speedTask = null;
        pingTask = null;
        adapterTask = null;
        if (executor != null) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            executor = null;
        }
        sampler.reset();
    }

    private void sampleSpeeds() {
        if (!running.get()) {
            return;
        }
        try {
            SpeedSample sample = sampler.sample();
            if (running.get()) {
                saveHistoryIfDue(sample);
                notifySpeed(sample);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (running.get()) {
                reportError("Network sampling interrupted");
            }
        } catch (Exception ex) {
            reportError("Network sampling error: " + messageOf(ex));
        }
    }

    private void saveHistoryIfDue(SpeedSample sample) {
        if (sample.warning() != null) {
            return;
        }
        long now = System.nanoTime();
        if (lastHistorySaveNanos != 0L && now - lastHistorySaveNanos < HISTORY_INTERVAL_NANOS) {
            return;
        }
        lastHistorySaveNanos = now;
        try {
            historyRepository.save(sample);
        } catch (SQLException ex) {
            reportError("Could not save network history: " + messageOf(ex));
        }
    }

    public List<SpeedHistoryEntry> getRecentHistory(int limit) throws SQLException {
        return historyRepository.findRecent(limit);
    }

    private void refreshAdapters() {
        if (!running.get()) {
            return;
        }
        try {
            sampler.refreshAdapterDetails();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (running.get()) {
                reportError("Adapter refresh interrupted");
            }
        } catch (Exception ex) {
            reportError("Adapter details error: " + messageOf(ex));
        }
    }

    private void samplePing() {
        if (!running.get()) {
            return;
        }
        try {
            PingResult result = pingProbe.ping(pingHost);
            if (running.get()) {
                notifyPing(result);
            }
        } catch (Exception ex) {
            reportError("Ping error: " + messageOf(ex));
        }
    }

    private void notifySpeed(SpeedSample sample) {
        try {
            speedListener.accept(sample);
        } catch (RuntimeException ex) {
            reportError("Speed listener error: " + messageOf(ex));
        }
    }

    private void notifyPing(PingResult result) {
        try {
            pingListener.accept(result);
        } catch (RuntimeException ex) {
            reportError("Ping listener error: " + messageOf(ex));
        }
    }

    private void reportError(String message) {
        try {
            errorListener.accept(message);
        } catch (RuntimeException ignored) {
            // A UI callback failure must not cancel a scheduled background task.
        }
    }

    private static String messageOf(Exception exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    private static void cancel(ScheduledFuture<?> task) {
        if (task != null) {
            task.cancel(true);
        }
    }

    private static ThreadFactory daemonFactory() {
        AtomicInteger index = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable);
            thread.setName("netspeed-monitor-" + index.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        stop();
        try {
            historyRepository.close();
        } catch (SQLException ex) {
            reportError("Could not close network history database: " + messageOf(ex));
        }
    }
}
