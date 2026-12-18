package com.paylink;

import com.paylink.audit.AuditRecorder;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-24: an admin updates fee and limit values at runtime. Rows live in
 * {@code configuration_settings} and {@link ConfigService} reads them on every call,
 * so a change takes effect on the very next bill inquiry or payment — no redeploy.
 *
 * <p>Only <em>existing</em> keys can be updated (unknown keys are rejected with 400);
 * the set of legal keys is the seed in {@code V2__configuration_settings.sql}, which
 * keeps the configuration surface explicit. Every change writes an audit row with the
 * old and new value (FR-25).</p>
 */
@Service
public class ConfigAdminService {

  private final ConfigurationSettingRepository settings;
  private final AuditRecorder auditRecorder;

  public ConfigAdminService(ConfigurationSettingRepository settings, AuditRecorder auditRecorder) {
    this.settings = settings;
    this.auditRecorder = auditRecorder;
  }

  /** Read-only view of one setting, so entities never leave the module. */
  public record ConfigSettingView(String key, String value, String description) {
  }

  /** All settings, ordered by key. */
  @Transactional(readOnly = true)
  public List<ConfigSettingView> listAll() {
    return settings.findAll().stream()
        .sorted(Comparator.comparing(ConfigurationSetting::getKey))
        .map(setting -> new ConfigSettingView(
            setting.getKey(), setting.getValue(), setting.getDescription()))
        .toList();
  }

  /**
   * Updates the value of an existing key and audits the change. Throws
   * {@link IllegalStateException} (→ 400) when the key does not exist.
   */
  @Transactional
  public ConfigSettingView update(String key, String newValue, String actor) {
    ConfigurationSetting setting = settings
        .findById(key)
        .orElseThrow(() -> new IllegalStateException("Unknown configuration key: " + key));
    String oldValue = setting.getValue();
    setting.setValue(newValue);
    ConfigurationSetting saved = settings.save(setting);
    auditRecorder.record(
        actor, "CONFIG_UPDATED", key + ": " + oldValue + " -> " + newValue,
        "CONFIGURATION_SETTING", key);
    return new ConfigSettingView(saved.getKey(), saved.getValue(), saved.getDescription());
  }
}
