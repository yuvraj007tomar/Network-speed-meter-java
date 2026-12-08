package com.netspeedmeter.monitor;

import com.netspeedmeter.model.PingResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PingProbeTest {

    @Test
    void parsesReachableReplyIncludingLessThanOneMillisecond() {
        PingResult result = PingProbe.parseOutput("192.0.2.1", "Reply from 192.0.2.1: time<1ms TTL=128");

        assertTrue(result.reachable());
        assertEquals(1, result.latencyMs());
        assertEquals("Reply from 192.0.2.1", result.detail());
    }

    @Test
    void parsesTimeoutAndUnreachableResponses() {
        PingResult timeout = PingProbe.parseOutput("example.com", "Request timed out.");
        PingResult unreachable = PingProbe.parseOutput("example.com", "Destination host unreachable.");

        assertFalse(timeout.reachable());
        assertEquals("Request timed out", timeout.detail());
        assertFalse(unreachable.reachable());
        assertEquals("Destination host unreachable", unreachable.detail());
    }

    @Test
    void rejectsUnsafePingHostBeforeStartingAProcess() {
        PingResult result = new PingProbe().ping("8.8.8.8 & calc.exe");

        assertFalse(result.reachable());
        assertEquals("Invalid ping host", result.detail());
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void pingLocalhostUsesWindowsPingExe() {
        PingResult result = new PingProbe().ping("127.0.0.1");

        assertEquals("127.0.0.1", result.host());
        assertTrue(result.reachable(), "loopback ping should succeed: " + result.detail());
        assertTrue(result.latencyMs() != null && result.latencyMs() >= 0);
    }
}
