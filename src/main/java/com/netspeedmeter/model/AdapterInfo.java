package com.netspeedmeter.model;

import java.util.Objects;

public record AdapterInfo(
        String name,
        String description,
        String macAddress,
        String linkSpeed,
        String status,
        int interfaceIndex,
        String ipv4,
        long receivedBytes,
        long sentBytes
) {
    public AdapterInfo {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(macAddress, "macAddress");
        Objects.requireNonNull(linkSpeed, "linkSpeed");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(ipv4, "ipv4");
        if (interfaceIndex < -1) {
            throw new IllegalArgumentException("interfaceIndex cannot be less than -1");
        }
        if (receivedBytes < 0 || sentBytes < 0) {
            throw new IllegalArgumentException("byte counters cannot be negative");
        }
    }

    public static AdapterInfo empty() {
        return new AdapterInfo("—", "No active adapter", "—", "—", "Unknown", -1, "—", 0L, 0L);
    }
}
