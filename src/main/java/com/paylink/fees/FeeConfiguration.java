package com.paylink.fees;

import com.paylink.ConfigService;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;

final class FeeConfiguration {

    private FeeConfiguration() {}

    static BigDecimal decimal(ConfigService config, String key) {
        String value = config.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Configuration key " + key + " must be a decimal number");
        }

        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Configuration key " + key + " must be a decimal number but was: " + value, e);
        }
    }

    static Money money(ConfigService config, String key) {
        BigDecimal value = decimal(config, key);
        if (value.signum() < 0) {
            throw new IllegalStateException("Configuration key " + key + " must not be negative");
        }
        return Money.of(value, Money.EGP);
    }
}
