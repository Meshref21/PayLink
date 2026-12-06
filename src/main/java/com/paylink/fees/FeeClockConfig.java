package com.paylink.fees;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Provides the application {@link Clock} bean defaulting to UTC. */
@Configuration
public class FeeClockConfig {

    /** Returns the system UTC clock used for time-based fee policies. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
