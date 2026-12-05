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
        return modes.getOrDefault(biller, settings.getDefaultMode());
    }

    public void setMode(String biller, FaultMode mode) {
        if (mode == null) {
            throw new IllegalArgumentException("mode is required");
        }
        modes.put(biller, mode);
    }

    public void apply(String biller) throws InterruptedException {
        switch (getMode(biller)) {
            case SLOW -> Thread.sleep(settings.getSlowDelayMs());
            case TIMEOUT -> Thread.sleep(settings.getTimeoutDelayMs());
            case REFUSE -> throw new RefusedBillerException(biller);
            case HEALTHY -> {
                // No fault to inject.
            }
        }
    }

    public static class RefusedBillerException extends RuntimeException {
        public RefusedBillerException(String biller) {
            super("Biller refused the request: " + biller);
        }
    }
}
