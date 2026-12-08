package com.netspeedmeter.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public record SpeedSample(
        Instant timestamp,
        double downloadMbps,
        double uploadMbps,
        AdapterInfo activeAdapter,
        List<AdapterInfo> adapters,
        String warning
) {
    public SpeedSample {
        Objects.requireNonNull(timestamp, "timestamp");
        Objects.requireNonNull(activeAdapter, "activeAdapter");
        adapters = List.copyOf(adapters);
        if (!Double.isFinite(downloadMbps) || downloadMbps < 0
                || !Double.isFinite(uploadMbps) || uploadMbps < 0) {
            throw new IllegalArgumentException("Speeds must be finite and non-negative");
        }
    }
}
