package com.paylink.account;

import com.paylink.audit.AuditRecorder;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FR-2: an admin upgrades a customer to the verified level after a simulated document
 * check, which raises the daily payment limit (verified accounts pay up to 30,000 EGP —
 * {@code DailyLimitRule} reads the level on every payment, so the change takes effect
 * immediately without a redeploy).
 *
 * <p>Staff accounts (ADMIN/SUPPORT) hold no wallet and are not payment actors, so they
 * cannot be upgraded. The operation is idempotent: upgrading an already-verified account
 * changes nothing and writes no audit row.</p>
 */
@Service
public class VerificationUpgradeService {

  private final UserRepository users;
  private final AuditRecorder auditRecorder;

  public VerificationUpgradeService(UserRepository users, AuditRecorder auditRecorder) {
    this.users = users;
    this.auditRecorder = auditRecorder;
  }

  /**
   * Upgrades the account to {@link VerificationLevel#VERIFIED}. Customers and agents are
   * valid targets (both are money-holding accounts with daily limits); staff roles are
   * rejected with {@link IllegalStateException} (mapped to 400).
   */
  @Transactional
  public User upgradeToVerified(UUID userId, String actor) {
    User user = users
        .findById(userId)
        .orElseThrow(() -> new IllegalStateException("No user with id " + userId));
    if (user.getRole() == Role.ADMIN || user.getRole() == Role.SUPPORT) {
      throw new IllegalStateException(
          "Staff accounts cannot be upgraded to verified: " + user.getRole());
    }
    if (user.getVerificationLevel() == VerificationLevel.VERIFIED) {
      return user;
    }
    user.setVerificationLevel(VerificationLevel.VERIFIED);
    User saved = users.save(user);
    auditRecorder.record(
        actor, "UPGRADE_VERIFIED", "verification level upgraded to VERIFIED",
        "USER", userId.toString());
    return saved;
  }

  /** FR-2 admin-console helper: resolves an account by its phone number. */
  @Transactional(readOnly = true)
  public Optional<User> lookupByPhoneNumber(String phoneNumber) {
    return users.findByPhoneNumber(phoneNumber);
  }
}
