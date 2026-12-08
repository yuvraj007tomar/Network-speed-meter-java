package com.netspeedmeter.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RollingWindowTest {

    @Test
    void keepsNewestGenericValuesAndReturnsAnImmutableSnapshot() {
        RollingWindow<String> window = new RollingWindow<>(3);
        window.add("first");
        window.add("second");
        window.add("third");
        window.add("fourth");

        assertEquals(3, window.size());
        assertEquals(java.util.List.of("second", "third", "fourth"), window.snapshot());
        assertThrows(UnsupportedOperationException.class, () -> window.snapshot().add("fifth"));
        window.clear();
        assertTrue(window.snapshot().isEmpty());
    }

    @Test
    void rejectsInvalidCapacityAndNullValues() {
        assertThrows(IllegalArgumentException.class, () -> new RollingWindow<>(0));
        RollingWindow<Integer> window = new RollingWindow<>(1);
        assertThrows(NullPointerException.class, () -> window.add(null));
    }
}
