package com.paylink.account;

import com.paylink.wallet.WalletService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration and login (FR-1, Phase-1 decision: phone + password, one login for
 * all roles). Registering a user and creating their wallet happen in the same
 * transaction — the ERD relation users ||--|| wallets (exactly one wallet each).
 */
@Service
public class AuthService {

  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final JwtService jwtService;
  private final WalletService walletService;

  public AuthService(
      UserRepository users,
      PasswordEncoder passwordEncoder,
      JwtService jwtService,
      WalletService walletService) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.jwtService = jwtService;
    this.walletService = walletService;
  }

  /** Registers a customer with the basic verification level (FR-1). */
  @Transactional
  public User register(String fullName, String phoneNumber, String email, String rawPassword) {
    if (users.existsByPhoneNumber(phoneNumber)) {
      throw new AccountAlreadyExistsException(
          "An account with phone number " + phoneNumber + " already exists");
    }
    User user = new User();
    user.setFullName(fullName);
    user.setPhoneNumber(phoneNumber);
    user.setEmail(email);
    user.setPasswordHash(passwordEncoder.encode(rawPassword));
    user.setRole(Role.CUSTOMER);
    user.setVerificationLevel(VerificationLevel.BASIC);
    user.setStatus(AccountStatus.ACTIVE);
    user = users.save(user);
    walletService.createForUser(user.getId());
    return user;
  }

  /** Logs in any role with phone + password; returns a signed JWT (design §3). */
  @Transactional(readOnly = true)
  public LoginResult login(String phoneNumber, String rawPassword) {
    User user =
        users
            .findByPhoneNumber(phoneNumber)
            .orElseThrow(
                () -> new InvalidCredentialsException("Unknown phone number or wrong password"));
    if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
      throw new InvalidCredentialsException("Unknown phone number or wrong password");
    }
    String token = jwtService.encode(user.getId(), user.getRole(), user.getVerificationLevel());
    return new LoginResult(token, user);
  }

  /** Login outcome: the signed JWT plus the logged-in user. */
  public record LoginResult(String token, User user) {}
}
