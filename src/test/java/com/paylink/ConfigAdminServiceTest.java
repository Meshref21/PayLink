package com.paylink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.audit.AuditRecorder;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** FR-24: updates an existing key, audits old→new, rejects unknown keys. */
@ExtendWith(MockitoExtension.class)
class ConfigAdminServiceTest {

  @Mock private ConfigurationSettingRepository settings;
  @Mock private AuditRecorder auditRecorder;

  @InjectMocks private ConfigAdminService service;

  private ConfigurationSetting limitDailyBasic;

  @BeforeEach
  void setUp() {
    // The entity's key/description are immutable (seeded by V2); only value is mutable.
    limitDailyBasic = new ConfigurationSetting();
    limitDailyBasic.setValue("5000.00");
  }

  @Test
  void updatesAnExistingKeyAndAuditsTheChange() {
    when(settings.findById("limit.daily.basic")).thenReturn(Optional.of(limitDailyBasic));
    when(settings.save(any(ConfigurationSetting.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ConfigAdminService.ConfigSettingView view =
        service.update("limit.daily.basic", "6000.00", "admin:1");

    assertThat(view.value()).isEqualTo("6000.00");
    verify(settings).save(limitDailyBasic);
    verify(auditRecorder).record(eq("admin:1"), eq("CONFIG_UPDATED"),
        eq("limit.daily.basic: 5000.00 -> 6000.00"), eq("CONFIGURATION_SETTING"),
        eq("limit.daily.basic"));
  }

  @Test
  void unknownKeyIsRejected() {
    when(settings.findById("does.not.exist")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.update("does.not.exist", "1.00", "admin:1"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Unknown configuration key");
    verify(settings, never()).save(any());
  }
}
