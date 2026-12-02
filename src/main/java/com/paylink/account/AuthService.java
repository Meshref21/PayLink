package com.paylink.account;

import com.paylink.exceptions.AccountAlreadyExistsException;
import com.paylink.exceptions.AgentCodeAlreadyExistsException;
import com.paylink.exceptions.InvalidCredentialsException;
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
  private final AgentRepository agentRepository;

  public AuthService(
      UserRepository users,
      PasswordEncoder passwordEncoder,
      JwtService jwtService,
      WalletService walletService,
      AgentRepository agentRepository) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.jwtService = jwtService;
    this.walletService = walletService;
    this.agentRepository = agentRepository;
  }

  /** Registers a customer with the basic verification level (FR-1). */
  @Transactional
  public User register(String fullName, String phoneNumber, String email, String rawPassword) {
    ensureUniqueAccount(phoneNumber, email);
    Customer user = new Customer();
    user.setFullName(fullName);
    user.setPhoneNumber(phoneNumber);
    user.setEmail(email);
    user.setPasswordHash(passwordEncoder.encode(rawPassword));
    user = users.save(user);
    walletService.createForUser(user.getId());
    return user;
  }

  /** Registers an agent (FR-17 onboarding) with their own wallet. */
  @Transactional
  public Agent registerAgent(
      String fullName, String phoneNumber, String email, String rawPassword, String agentCode) {
    ensureUniqueAccount(phoneNumber, email);
    if (agentRepository.existsByAgentCode(agentCode)) {
      throw new AgentCodeAlreadyExistsException("Agent code " + agentCode + " already exists");
    }
    Agent agent = new Agent();
    agent.setFullName(fullName);
    agent.setPhoneNumber(phoneNumber);
    agent.setEmail(email);
    agent.setPasswordHash(passwordEncoder.encode(rawPassword));
    agent.setAgentCode(agentCode);
    agent = users.save(agent);
    walletService.createForUser(agent.getId());
    return agent;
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

  private void ensureUniqueAccount(String phoneNumber, String email) {
    if (users.existsByPhoneNumber(phoneNumber)) {
      throw new AccountAlreadyExistsException(
          "An account with phone number " + phoneNumber + " already exists");
    }
    if (email != null && users.existsByEmail(email)) {
      throw new AccountAlreadyExistsException("An account with email " + email + " already exists");
    }
  }

  /** Login outcome: the signed JWT plus the logged-in user. */
  public record LoginResult(String token, User user) {}
}
