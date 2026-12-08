package com.netspeedmeter.model;

import java.time.Instant;

public record SpeedHistoryEntry(
        Instant timestamp,
        double downloadMbps,
        double uploadMbps,
        String adapterName
) {
}
