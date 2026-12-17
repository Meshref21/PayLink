package com.paylink.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables {@code @Scheduled} background jobs unless disabled via
 * {@code paylink.scheduling.enabled=false}.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
    name = "paylink.scheduling.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class SchedulingConfig {}
