package com.netspeedmeter.monitor;

import com.netspeedmeter.model.SpeedSample;

/** Supplies live network measurements and adapter details. */
public interface NetworkSampler {

    SpeedSample sample() throws Exception;

    void refreshAdapterDetails() throws Exception;

    void reset();
}
