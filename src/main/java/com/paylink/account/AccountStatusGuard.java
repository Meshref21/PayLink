package com.paylink.account;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountStatusGuard {

  private final UserRepository users;

  public AccountStatusGuard(UserRepository users) {
    this.users = users;
  }

  @Transactional(readOnly = true)
  public void requireActive(UUID userId) {
    User user =
        users
            .findById(userId)
            .orElseThrow(() -> new IllegalStateException("Account not found: " + userId));
    if (user.getStatus() != AccountStatus.ACTIVE) {
      throw new IllegalStateException(
          "Account is blocked. Please contact support");
    }
  }
}
