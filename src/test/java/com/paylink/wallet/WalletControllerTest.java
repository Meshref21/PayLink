package com.paylink.wallet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.account.Customer;
import com.paylink.account.User;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** API contract tests of the wallet endpoints (FR-3, FR-4). */
@WebMvcTest(WalletController.class)
class WalletControllerTest {

  @Autowired
  private MockMvc mvc;

  @MockitoBean
  private WalletService walletService;

  private UUID userId;
  private UUID walletId;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    walletId = UUID.randomUUID();
  }

  private Wallet walletFor(UUID ownerUserId) {
    User owner = new Customer();
    owner.setId(ownerUserId);
    Wallet wallet = new Wallet();
    wallet.setId(walletId);
    wallet.setUser(owner);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
    return wallet;
  }

  @Test
  void balanceReturnsAvailableAndHeldSeparately() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));
    when(walletService.getAvailableBalance(walletId)).thenReturn(new BigDecimal("647.50"));
    when(walletService.getHeldBalance(walletId)).thenReturn(new BigDecimal("352.50"));

    mvc.perform(
            get("/wallet/balance")
                .with(
                    jwt()
                        .jwt(j -> j.subject(userId.toString()))
                        .authorities(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_CUSTOMER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(647.50))
        .andExpect(jsonPath("$.held").value(352.50))
        .andExpect(jsonPath("$.currency").value("EGP"));
  }

  @Test
  void topUpReturnsReferenceAndNewBalance() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));
    Wallet wallet = walletFor(userId);
    LedgerEntry entry = new LedgerEntry();
    entry.setWallet(wallet);
    entry.setEntryType(LedgerEntryType.TOP_UP);
    entry.setBalanceBucket(BalanceBucket.AVAILABLE);
    entry.setDirection(EntryDirection.CREDIT);
    entry.setAmount(new BigDecimal("500.00"));
    entry.setCurrency("EGP");
    entry.setReferenceCode("LE-123");
    when(walletService.topUp(any(), any(), any())).thenReturn(entry);
    when(walletService.getAvailableBalance(walletId)).thenReturn(new BigDecimal("500.00"));

    mvc.perform(
            post("/wallet/topup")
                .with(
                    jwt()
                        .jwt(j -> j.subject(userId.toString()))
                        .authorities(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_CUSTOMER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 500.00, \"source\": \"simulated card\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.referenceCode").value("LE-123"))
        .andExpect(jsonPath("$.amount").value(500.00))
        .andExpect(jsonPath("$.newBalance").value(500.00));
  }

  @Test
  void topUpWithNonPositiveAmountIsRejected() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));
    when(walletService.topUp(any(), any(), any()))
        .thenThrow(new IllegalArgumentException("Amount must be positive, got 0"));

    mvc.perform(
            post("/wallet/topup")
                .with(
                    jwt()
                        .jwt(j -> j.subject(userId.toString()))
                        .authorities(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_CUSTOMER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 0, \"source\": \"card\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").isNotEmpty());
  }

  @Test
  void adminRoleIsForbiddenOnWalletEndpoints() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));

    mvc.perform(
            get("/wallet/balance")
                .with(
                    jwt()
                        .jwt(j -> j.subject(userId.toString()))
                        .authorities(
                            new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                "ROLE_ADMIN"))))
        .andExpect(status().isForbidden());
  }
}
