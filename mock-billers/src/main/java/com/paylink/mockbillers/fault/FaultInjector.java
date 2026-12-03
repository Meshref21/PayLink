package com.paylink.mockbillers.fault;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class FaultInjector {
    private final FaultSettings settings;
    private final Map<String, FaultMode> modes = new ConcurrentHashMap<>();

    public FaultInjector(FaultSettings settings) {
        this.settings = settings;
    }

    public FaultMode getMode(String biller) {
        return FaultMode.HEALTHY;
    }

    public void setMode(String biller, FaultMode mode) {
    }

    public void apply(String biller) throws InterruptedException {
    }
}
