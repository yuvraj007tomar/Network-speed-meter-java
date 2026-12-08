package com.netspeedmeter.monitor;

import com.netspeedmeter.database.DatabaseManager;
import com.netspeedmeter.database.SpeedSampleRepository;
import com.netspeedmeter.model.AdapterInfo;
import com.netspeedmeter.model.PingResult;
import com.netspeedmeter.model.SpeedSample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MonitorServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void startStopPublishesOnBackgroundThreadsAndPersistsHistory() throws Exception {
        FakeSampler sampler = new FakeSampler();
        SpeedSampleRepository repository = new SpeedSampleRepository(
                new DatabaseManager(tempDir.resolve("history/network-history.db")));
        MonitorService service = new MonitorService(sampler,
                host -> new PingResult(host, true, 3, "Reply from " + host), repository);
        CountDownLatch samplesArrived = new CountDownLatch(2);
        CountDownLatch pingArrived = new CountDownLatch(1);
        AtomicReference<String> callbackThread = new AtomicReference<>();
        CopyOnWriteArrayList<SpeedSample> samples = new CopyOnWriteArrayList<>();

        service.setSpeedListener(sample -> {
            callbackThread.set(Thread.currentThread().getName());
            samples.add(sample);
            samplesArrived.countDown();
        });
        service.setPingListener(result -> pingArrived.countDown());

        try (service) {
            service.start();
            service.start();
            assertTrue(service.isRunning());
            assertTrue(samplesArrived.await(3, TimeUnit.SECONDS), "speed samples should arrive");
            assertTrue(pingArrived.await(3, TimeUnit.SECONDS), "ping results should arrive");
            assertTrue(callbackThread.get().startsWith("netspeed-monitor-"));
            assertTrue(samples.stream().allMatch(sample -> Double.isFinite(sample.downloadMbps())));
            assertTrue(samples.stream().allMatch(sample -> Double.isFinite(sample.uploadMbps())));

            service.stop();
            assertFalse(service.isRunning());
            int stoppedCount = samples.size();
            Thread.sleep(500);
            assertEquals(stoppedCount, samples.size(), "callbacks should stop after shutdown completes");
            assertFalse(service.getRecentHistory(10).isEmpty(), "the first measurement should be persisted");
            service.close();
            assertThrows(IllegalStateException.class, service::start);
        }
    }

    @Test
    void listenerFailuresAreReportedWithoutStoppingScheduledWork() throws Exception {
        FakeSampler sampler = new FakeSampler();
        SpeedSampleRepository repository = new SpeedSampleRepository(
                new DatabaseManager(tempDir.resolve("listener-errors.db")));
        MonitorService service = new MonitorService(sampler, host -> PingResult.idle(host), repository);
        CountDownLatch listenerErrors = new CountDownLatch(2);
        AtomicInteger errors = new AtomicInteger();
        service.setSpeedListener(sample -> {
            throw new IllegalStateException("UI listener failed");
        });
        service.setErrorListener(message -> {
            if (message.contains("Speed listener error")) {
                errors.incrementAndGet();
                listenerErrors.countDown();
            }
        });

        try (service) {
            service.start();
            assertTrue(listenerErrors.await(2, TimeUnit.SECONDS));
            assertTrue(service.isRunning());
            assertTrue(errors.get() >= 2, "the periodic task should continue after a callback error");
        }
    }

    private static final class FakeSampler implements NetworkSampler {
        private final AtomicInteger sampleCount = new AtomicInteger();

        @Override
        public SpeedSample sample() {
            int count = sampleCount.incrementAndGet();
            return new SpeedSample(Instant.now(), count, count / 2.0, adapter(),
                    List.of(adapter()), null);
        }

        @Override
        public void refreshAdapterDetails() {
            // Adapter details are available in the deterministic test sample.
        }

        @Override
        public void reset() {
            sampleCount.set(0);
        }
    }

    private static AdapterInfo adapter() {
        return new AdapterInfo("test-adapter", "Test adapter", "00:00:00:00:00:01",
                "1 Gbps", "Up", 1, "127.0.0.1", 100, 50);
    }
}
