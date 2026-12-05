package com.paylink.mockbillers.fault;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "mock-billers")
public class FaultSettings {
    private FaultMode defaultMode = FaultMode.HEALTHY;
    private long slowDelayMs;
    private long timeoutDelayMs;

    public FaultMode getDefaultMode() {
        return defaultMode;
    }

    public void setDefaultMode(FaultMode defaultMode) {
        this.defaultMode = defaultMode;
    }

    public long getSlowDelayMs() {
        return slowDelayMs;
    }

    public void setSlowDelayMs(long slowDelayMs) {
        this.slowDelayMs = slowDelayMs;
    }

    public long getTimeoutDelayMs() {
        return timeoutDelayMs;
    }

    public void setTimeoutDelayMs(long timeoutDelayMs) {
        this.timeoutDelayMs = timeoutDelayMs;
    }
}
