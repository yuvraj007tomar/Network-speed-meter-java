package com.netspeedmeter.model;

import java.util.Objects;

public record PingResult(String host, boolean reachable, Integer latencyMs, String detail) {
    public PingResult {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(detail, "detail");
        if (latencyMs != null && latencyMs < 0) {
            throw new IllegalArgumentException("latencyMs cannot be negative");
        }
        if (reachable && latencyMs == null) {
            throw new IllegalArgumentException("A reachable ping must include its latency");
        }
    }

    public static PingResult idle(String host) {
        return new PingResult(host, false, null, "Idle");
    }
}
