package com.paylink.fees;

import com.paylink.ConfigService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

/**
 * Evaluates the zero-fee promotion window rule (FR-16.2) from live configuration (FR-24).
 */
@Component
public class PromotionPolicy {

    private static final String KEY_ENABLED = "promotion.enabled";
    private static final String KEY_BILLER_CODE = "promotion.biller_code";
    private static final String KEY_START = "promotion.start";
    private static final String KEY_END = "promotion.end";

    private final ConfigService config;
    private final Clock clock;

    /**
     * Creates a policy reading promotion settings on demand and evaluating against {@code clock}.
     */
    public PromotionPolicy(ConfigService config, Clock clock) {
        this.config = config;
        this.clock = clock;
    }

    /**
     * Returns {@code true} when the zero-fee promotion is enabled, matches {@code billerCode}
     * (case-insensitive, trimmed), and the current time is within {@code [start, end]} inclusive.
     */
    public boolean isActiveFor(String billerCode) {
        if (!isEnabled()) {
            return false;
        }

        LocalDateTime start = parseDateTime(KEY_START);
        LocalDateTime end = parseDateTime(KEY_END);
        if (start.isAfter(end)) {
            throw new IllegalStateException(
                    "Configuration " + KEY_START + " (" + start
                            + ") must not be after " + KEY_END + " (" + end + ")");
        }

        String configuredBiller = config.get(KEY_BILLER_CODE);
        if (billerCode == null || configuredBiller == null || configuredBiller.isBlank()) {
            return false;
        }
        if (!configuredBiller.trim().equalsIgnoreCase(billerCode.trim())) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        return !now.isBefore(start) && !now.isAfter(end);
    }

    private boolean isEnabled() {
        String value = config.get(KEY_ENABLED);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Configuration key " + KEY_ENABLED + " must be true or false");
        }
        String normalized = value.trim();
        if ("true".equalsIgnoreCase(normalized)) {
            return true;
        }
        if ("false".equalsIgnoreCase(normalized)) {
            return false;
        }
        throw new IllegalStateException(
                "Configuration key " + KEY_ENABLED + " must be true or false but was: " + value);
    }

    private LocalDateTime parseDateTime(String key) {
        String value = config.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Configuration key " + key + " must be an ISO-8601 date-time");
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new IllegalStateException(
                    "Configuration key " + key + " must be an ISO-8601 date-time but was: "
                            + value,
                    e);
        }
    }
}
