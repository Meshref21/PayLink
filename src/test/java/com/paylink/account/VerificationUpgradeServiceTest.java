package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.audit.AuditRecorder;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** FR-2: admin upgrades a customer to verified; staff are rejected; repeat is a no-op. */
@ExtendWith(MockitoExtension.class)
class VerificationUpgradeServiceTest {

  @Mock private UserRepository users;
  @Mock private AuditRecorder auditRecorder;

  @InjectMocks private VerificationUpgradeService service;

  private UUID userId;
  private Customer customer;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    customer = new Customer();
    when(users.findById(userId)).thenReturn(Optional.of(customer));
  }

  @Test
  void upgradesBasicCustomerAndAudits() {
    when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    User upgraded = service.upgradeToVerified(userId, "admin:1");

    assertThat(upgraded.getVerificationLevel()).isEqualTo(VerificationLevel.VERIFIED);
    verify(users).save(upgraded);
    verify(auditRecorder).record(eq("admin:1"), eq("UPGRADE_VERIFIED"),
        any(), eq("USER"), eq(userId.toString()));
  }

  @Test
  void upgradingAnAgentIsAllowed() {
    Agent agent = new Agent();
    when(users.findById(userId)).thenReturn(Optional.of(agent));
    when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    assertThat(service.upgradeToVerified(userId, "admin:1").getVerificationLevel())
        .isEqualTo(VerificationLevel.VERIFIED);
  }

  @Test
  void staffAccountsCannotBeUpgraded() {
    Admin admin = new Admin();
    when(users.findById(userId)).thenReturn(Optional.of(admin));

    assertThatThrownBy(() -> service.upgradeToVerified(userId, "admin:1"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Staff accounts");
    verify(users, never()).save(any());
  }

  @Test
  void upgradingAnAlreadyVerifiedAccountChangesNothing() {
    customer.setVerificationLevel(VerificationLevel.VERIFIED);

    User result = service.upgradeToVerified(userId, "admin:1");

    assertThat(result.getVerificationLevel()).isEqualTo(VerificationLevel.VERIFIED);
    verify(users, never()).save(any());
    verify(auditRecorder, never()).record(any(), any(), any(), any(), any());
  }

  @Test
  void unknownUserIsRejected() {
    when(users.findById(userId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.upgradeToVerified(userId, "admin:1"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("No user");
  }
}
