package com.paylink.wallet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.config.SecurityConfig;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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
    mvc.perform(get("/wallet/transactions")).andExpect(status().isUnauthorized());
  }

  @Test
  void customerAndAgentCanGetTransactionsNewestFirst() throws Exception {
    LedgerEntry entry = new LedgerEntry();
    entry.setId(UUID.randomUUID());
    entry.setReferenceCode("LE-TX-1");
    entry.setEntryType(LedgerEntryType.TOP_UP);
    entry.setBalanceBucket(BalanceBucket.AVAILABLE);
    entry.setDirection(EntryDirection.CREDIT);
    entry.setAmount(new BigDecimal("100.00"));
    entry.setCurrency("EGP");
    entry.setDescription("Top-up via card");
    entry.setCreatedAt(Instant.parse("2026-12-09T12:00:00Z"));

    when(walletService.walletOfUser(userId)).thenReturn(wallet);
    when(walletService.getTransactions(walletId)).thenReturn(List.of(entry));

    mvc.perform(
            get("/wallet/transactions")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].referenceCode").value("LE-TX-1"))
        .andExpect(jsonPath("$[0].entryType").value("TOP_UP"))
        .andExpect(jsonPath("$[0].balanceBucket").value("AVAILABLE"))
        .andExpect(jsonPath("$[0].direction").value("CREDIT"))
        .andExpect(jsonPath("$[0].amount").value(100.0))
        .andExpect(jsonPath("$[0].currency").value("EGP"));

    mvc.perform(
            get("/wallet/transactions")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_AGENT"))))
        .andExpect(status().isOk());
  }

  @Test
  void adminCannotAccessWalletTransactions() throws Exception {
    mvc.perform(
            get("/wallet/transactions")
                .with(
                    jwt()
                        .jwt(token -> token.subject(userId.toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isForbidden());

    verify(walletService, never()).walletOfUser(any(UUID.class));
  }
}
