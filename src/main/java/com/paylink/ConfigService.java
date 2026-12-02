
package com.paylink;

import java.math.BigDecimal;

import org.springframework.stereotype.Service;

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
        String value = get(key);
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Configuration key " + key + " must be a whole number but was: " + value, e);
        }
    }

    public BigDecimal getDecimal(String key) {
        String value = get(key);
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Configuration key " + key + " must be a decimal number but was: " + value, e);
        }
    }
}