package com.netspeedmeter.database;

import com.netspeedmeter.model.AdapterInfo;
import com.netspeedmeter.model.SpeedHistoryEntry;
import com.netspeedmeter.model.SpeedSample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpeedSampleRepositoryTest {

    private static final String JDBC_TEST_NAME = "Adapter'; DELETE FROM speed_samples; --";

    @TempDir
    Path tempDir;

    @Test
    void persistsOrdersLimitsAndClearsMeasurementsWithPreparedStatements() throws Exception {
        Instant firstTime = Instant.parse("2026-01-01T00:00:00Z");
        try (SpeedSampleRepository repository = new SpeedSampleRepository(
                new DatabaseManager(tempDir.resolve("history.db")))) {
            for (int index = 0; index < 105; index++) {
                repository.save(sample(firstTime.plusMillis(index), index));
            }

            List<SpeedHistoryEntry> latest = repository.findRecent(10_000);
            assertEquals(100, latest.size(), "history reads are bounded to the newest 100 rows");
            assertEquals(firstTime.plusMillis(104), latest.getFirst().timestamp());
            assertEquals(firstTime.plusMillis(5), latest.getLast().timestamp());
            assertEquals(JDBC_TEST_NAME, latest.getFirst().adapterName());
            assertEquals(1, repository.findRecent(0).size(), "invalid limits are clamped safely");

            repository.close();
            assertFalse(repository.findRecent(1).isEmpty(), "saved rows remain available after reconnecting");
            repository.clear();
            assertTrue(repository.findRecent(20).isEmpty());
        }
    }

    private static SpeedSample sample(Instant timestamp, int index) {
        AdapterInfo adapter = new AdapterInfo(JDBC_TEST_NAME, "Test adapter", "00:00:00:00:00:01",
                "1 Gbps", "Up", 1, "192.0.2.1", index, index);
        return new SpeedSample(timestamp, index, index / 2.0, adapter, List.of(adapter), null);
    }
}
