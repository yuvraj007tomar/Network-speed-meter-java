package com.netspeedmeter.model;

import java.time.Instant;
import java.util.Objects;

public record SpeedHistoryEntry(
        Instant timestamp,
        double downloadMbps,
        double uploadMbps,
        String adapterName
) {
    public SpeedHistoryEntry {
        Objects.requireNonNull(timestamp, "timestamp");
        Objects.requireNonNull(adapterName, "adapterName");
        if (!Double.isFinite(downloadMbps) || downloadMbps < 0
                || !Double.isFinite(uploadMbps) || uploadMbps < 0) {
            throw new IllegalArgumentException("Speeds must be finite and non-negative");
        }
    }
}
