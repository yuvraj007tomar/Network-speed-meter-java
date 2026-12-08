package com.netspeedmeter.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelValidationTest {

    private static final AdapterInfo ADAPTER = new AdapterInfo("adapter", "Test adapter", "00:00:00:00:00:01",
            "1 Gbps", "Up", 1, "192.0.2.1", 10, 20);

    @Test
    void speedSampleCopiesItsGenericAdapterCollectionAndRejectsInvalidRates() {
        List<AdapterInfo> adapters = new ArrayList<>(List.of(ADAPTER));
        SpeedSample sample = new SpeedSample(Instant.now(), 1.25, 0.5, ADAPTER, adapters, null);
        adapters.clear();

        assertEquals(1, sample.adapters().size());
        assertThrows(UnsupportedOperationException.class, () -> sample.adapters().clear());
        assertThrows(IllegalArgumentException.class,
                () -> new SpeedSample(Instant.now(), Double.NaN, 0, ADAPTER, List.of(ADAPTER), null));
    }

    @Test
    void rejectsInvalidAdapterCountersAndReachablePingsWithoutLatency() {
        assertThrows(IllegalArgumentException.class,
                () -> new AdapterInfo("adapter", "Test", "—", "—", "Up", 1,
                        "192.0.2.1", -1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new PingResult("192.0.2.1", true, null, "Reply"));
    }
}
