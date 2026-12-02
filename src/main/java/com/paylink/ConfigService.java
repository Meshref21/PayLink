package com.paylink;

import java.math.BigDecimal;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import com.paylink.shared.money.Money;

@Service
public class ConfigService {

    private final ConfigurationSettingRepository repository;

    public ConfigService(ConfigurationSettingRepository repository) {
        this.repository = repository;
    }

    public String get(String key) {
        return repository.findById(key)
                .map(ConfigurationSetting::getValue)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing configuration key: " + key));
    }

    public int getInt(String key) {
        return parse(key, Integer::parseInt, "a whole number");
    }

    public BigDecimal getDecimal(String key) {
        return parse(key, BigDecimal::new, "a decimal number");
    }

    private <T> T parse(String key, Function<String, T> parser, String expected) {
        String value = get(key);
        try {
            return parser.apply(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Configuration key " + key + " must be " + expected
                            + " but was: " + value, e);
        }
    }

    /** Reads an EGP amount setting, e.g. limit.daily.basic. Not for rates such as fee.percentage.rate. */
    public Money getMoney(String key) {
        return Money.of(getDecimal(key), Money.EGP);
    }
}