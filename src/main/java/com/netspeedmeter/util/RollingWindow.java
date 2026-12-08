package com.netspeedmeter.util;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;

/** A bounded, thread-safe FIFO collection that retains the newest values. */
public final class RollingWindow<T> {

    private final int capacity;
    private final ArrayDeque<T> values;

    public RollingWindow(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        this.capacity = capacity;
        values = new ArrayDeque<>(capacity);
    }

    public synchronized void add(T value) {
        values.addLast(Objects.requireNonNull(value, "value"));
        if (values.size() > capacity) {
            values.removeFirst();
        }
    }

    public synchronized void clear() {
        values.clear();
    }

    public synchronized int size() {
        return values.size();
    }

    public synchronized List<T> snapshot() {
        return List.copyOf(values);
    }
}
