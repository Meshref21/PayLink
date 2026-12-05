package com.paylink.mockbillers.fault;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FaultInjectorTest {
    private final FaultSettings settings = testSettings();
    private final FaultInjector injector = new FaultInjector(settings);

    @Test
    void defaultsToHealthyAndOverridesPerBiller() {
        assertThat(injector.getMode("electric")).isEqualTo(FaultMode.HEALTHY);

        injector.setMode("electric", FaultMode.REFUSE);

        assertThat(injector.getMode("electric")).isEqualTo(FaultMode.REFUSE);
        assertThat(injector.getMode("water")).isEqualTo(FaultMode.HEALTHY);
    }

    @Test
    void slowAndTimeoutModesUseConfiguredDelays() throws InterruptedException {
        injector.setMode("electric", FaultMode.SLOW);
        long slowStart = System.nanoTime();
        injector.apply("electric");
        long slowElapsed = (System.nanoTime() - slowStart) / 1_000_000;

        assertThat(slowElapsed).isGreaterThanOrEqualTo(20);

        injector.setMode("electric", FaultMode.TIMEOUT);
        long timeoutStart = System.nanoTime();
        injector.apply("electric");
        long timeoutElapsed = (System.nanoTime() - timeoutStart) / 1_000_000;

        assertThat(timeoutElapsed).isGreaterThanOrEqualTo(30);
    }

    private static FaultSettings testSettings() {
        FaultSettings value = new FaultSettings();
        value.setDefaultMode(FaultMode.HEALTHY);
        value.setSlowDelayMs(20);
        value.setTimeoutDelayMs(30);
        return value;
    }
}
