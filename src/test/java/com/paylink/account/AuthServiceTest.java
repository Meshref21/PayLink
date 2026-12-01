package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.wallet.WalletService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Unit tests of registration and login (FR-1, Phase-1 login decision). */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

  @Mock
  private UserRepository users;

  @Mock
  private PasswordEncoder passwordEncoder;

  @Mock
  private JwtService jwtService;

  @Mock
  private WalletService walletService;

  @Mock
  private AgentRepository agentRepository;

  @InjectMocks
  private AuthService authService;

  @Test
  void registerCreatesBasicCustomerAndTheirWallet() {
    when(users.existsByPhoneNumber("0100000000")).thenReturn(false);
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    when(passwordEncoder.encode("secret123")).thenReturn("hashed");

    User user = authService.register("Sara", "0100000000", "sara@mail.com", "secret123");

    assertThat(user.getRole()).isEqualTo(Role.CUSTOMER);
    assertThat(user.getVerificationLevel()).isEqualTo(VerificationLevel.BASIC);
    assertThat(user.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    assertThat(user.getPasswordHash()).isEqualTo("hashed").isNotEqualTo("secret123");
    verify(walletService).createForUser(user.getId());
  }

  @Test
  void registerRejectsDuplicatePhoneNumberAndCreatesNoWallet() {
    when(users.existsByPhoneNumber("0100000000")).thenReturn(true);

    assertThatThrownBy(
            () -> authService.register("Sara", "0100000000", null, "secret123"))
        .isInstanceOf(AccountAlreadyExistsException.class);
    verify(users, never()).save(any(User.class));
    verify(walletService, never()).createForUser(any());
  }

  @Test
  void loginReturnsTokenForCorrectPassword() {
    User user = new Customer();
    user.setId(UUID.randomUUID());
    user.setPhoneNumber("0100000000");
    user.setPasswordHash("hashed");
    when(users.findByPhoneNumber("0100000000")).thenReturn(Optional.of(user));
    when(passwordEncoder.matches("secret123", "hashed")).thenReturn(true);
    when(jwtService.encode(user.getId(), user.getRole(), user.getVerificationLevel()))
        .thenReturn("jwt-token");

    AuthService.LoginResult result = authService.login("0100000000", "secret123");

    assertThat(result.token()).isEqualTo("jwt-token");
    assertThat(result.user().getId()).isEqualTo(user.getId());
  }

  @Test
  void loginRejectsWrongPasswordWithoutRevealingWhichFailed() {
    User user = new Customer();
    user.setPhoneNumber("0100000000");
    user.setPasswordHash("hashed");
    when(users.findByPhoneNumber("0100000000")).thenReturn(Optional.of(user));
    when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

    assertThatThrownBy(() -> authService.login("0100000000", "wrong"))
        .isInstanceOf(InvalidCredentialsException.class);
    verify(jwtService, never()).encode(any(), any(), any());
  }

  @Test
  void loginRejectsUnknownPhoneNumber() {
    when(users.findByPhoneNumber("0199999999")).thenReturn(Optional.empty());

    assertThatThrownBy(() -> authService.login("0199999999", "whatever"))
        .isInstanceOf(InvalidCredentialsException.class);
  }

  @Test
  void registerAgentCreatesAgentAndWallet() {
    when(users.existsByPhoneNumber("0100000005")).thenReturn(false);
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    when(passwordEncoder.encode("secret123")).thenReturn("hashed");

    Agent agent = authService.registerAgent("Shop", "0100000005", null, "secret123", "AG-9");

    assertThat(agent.getRole()).isEqualTo(Role.AGENT);
    assertThat(agent.getAgentCode()).isEqualTo("AG-9");
    verify(walletService).createForUser(agent.getId());
  }

  @Test
  void registerAgentRejectsDuplicateAgentCode() {
    when(users.existsByPhoneNumber(any())).thenReturn(false);
    when(agentRepository.existsByAgentCode("AG-1")).thenReturn(true);

    assertThatThrownBy(
            () -> authService.registerAgent("Shop", "0100000006", null, "secret123", "AG-1"))
        .isInstanceOf(AgentCodeAlreadyExistsException.class);
    verify(walletService, never()).createForUser(any());
  }
}
