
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
        return 0;
    }

    public BigDecimal getDecimal(String key) {
        return null;
    }
}