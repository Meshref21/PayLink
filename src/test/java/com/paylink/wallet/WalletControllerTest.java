package com.paylink.wallet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.account.AccountStatusGuard;
import com.paylink.catalog.BillerRepository;
import com.paylink.config.SecurityConfig;
import com.paylink.payment.PaymentRepository;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(WalletController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class WalletControllerTest {

  @Autowired private MockMvc mvc;

  @MockBean private WalletService walletService;
  @MockBean private AccountStatusGuard accountStatusGuard;
  @MockBean private PaymentRepository paymentRepository;
  @MockBean private BillerRepository billerRepository;

  private UUID userId;
  private UUID walletId;
  private Wallet wallet;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    walletId = UUID.randomUUID();
    wallet = new Wallet();
    wallet.setId(walletId);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
  }

  @Test
  void customerCanGetBalance() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(wallet);
    when(walletService.getAvailableBalance(walletId)).thenReturn(Money.egp("80.00"));
    when(walletService.getHeldBalance(walletId)).thenReturn(Money.egp("20.00"));

    mvc.perform(
            get("/wallet/balance")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(80.0))
        .andExpect(jsonPath("$.held").value(20.0))
        .andExpect(jsonPath("$.currency").value("EGP"));
  }

  @Test
  void customerCanTopUp() throws Exception {
    LedgerEntry entry = new LedgerEntry();
    entry.setReferenceCode("LE-test-reference");
    entry.setAmount(new BigDecimal("15.00"));
    when(walletService.walletOfUser(userId)).thenReturn(wallet);
    when(walletService.topUp(walletId, Money.egp("15.00"), "cash")).thenReturn(entry);
    when(walletService.getAvailableBalance(walletId)).thenReturn(Money.egp("95.00"));

    mvc.perform(
            post("/wallet/topup")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":15.00,\"source\":\"cash\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.referenceCode").value("LE-test-reference"))
        .andExpect(jsonPath("$.amount").value(15.0))
        .andExpect(jsonPath("$.newBalance").value(95.0));

    verify(walletService).topUp(walletId, Money.egp("15.00"), "cash");
  }

  @Test
  void blockedCustomerCannotTopUp() throws Exception {
    doThrow(new IllegalStateException("Account is blocked. Please contact support"))
        .when(accountStatusGuard)
        .requireActive(userId);

    mvc.perform(
            post("/wallet/topup")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":15.00,\"source\":\"cash\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Account is blocked. Please contact support"));

    verify(walletService, never()).topUp(any(UUID.class), any(), any());
  }

  @Test
  void adminCannotAccessCustomerWalletEndpoints() throws Exception {
    mvc.perform(
            get("/wallet/balance")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isForbidden());

    verify(walletService, never()).walletOfUser(any(UUID.class));
  }

  @Test
  void missingAuthenticationCannotAccessWallet() throws Exception {
    mvc.perform(get("/wallet/balance")).andExpect(status().isUnauthorized());
  }
}
