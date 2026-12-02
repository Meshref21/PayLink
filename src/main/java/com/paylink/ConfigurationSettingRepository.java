package com.paylink;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfigurationSettingRepository
        extends JpaRepository<ConfigurationSetting, String> {
}