package com.netspeedmeter.monitor;

import com.netspeedmeter.model.PingResult;

/** Performs one ping probe for a host. */
@FunctionalInterface
public interface PingClient {

    PingResult ping(String host);
}
