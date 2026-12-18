package com.paylink.wallet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.account.AccountStatusGuard;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerRepository;
import com.paylink.config.SecurityConfig;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** The customer transaction-history endpoint (FR-3): newest first, every entry type. */
@WebMvcTest(WalletController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=")
class WalletHistoryEndpointTest {

  @Autowired private MockMvc mvc;

  @MockBean private WalletService walletService;
  @MockBean private AccountStatusGuard accountStatusGuard;
  @MockBean private PaymentRepository paymentRepository;
  @MockBean private BillerRepository billerRepository;

  private UUID userId;
  private UUID walletId;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    walletId = UUID.randomUUID();
  }

  private LedgerEntry entry(String type, String bucket, String direction, String amount,
      String reference, String createdAt) {
    return entry(type, bucket, direction, amount, reference, createdAt, null);
  }

  private LedgerEntry entry(String type, String bucket, String direction, String amount,
      String reference, String createdAt, UUID paymentId) {
    LedgerEntry entry = new LedgerEntry();
    entry.setEntryType(LedgerEntryType.valueOf(type));
    entry.setBalanceBucket(BalanceBucket.valueOf(bucket));
    entry.setDirection(EntryDirection.valueOf(direction));
    entry.setAmount(new BigDecimal(amount));
    entry.setCurrency("EGP");
    entry.setReferenceCode(reference);
    entry.setDescription(reference + " description");
    entry.setCreatedAt(Instant.parse(createdAt));
    entry.setPaymentId(paymentId);
    return entry;
  }

  @Test
  void customerSeesHistoryNewestFirst() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(wallet());
    when(walletService.history(walletId)).thenReturn(List.of(
        entry("PAYMENT_SETTLED", "AVAILABLE", "DEBIT", "352.50", "PAY-2",
            "2026-12-17T10:05:00Z", UUID.randomUUID()),
        entry("TOP_UP", "AVAILABLE", "CREDIT", "500.00", "TOP-1",
            "2026-12-17T09:00:00Z", null)));
    Biller electroCo = new Biller("ElectroCo", "ELECTROCO");
    Payment settledPayment = new Payment(PaymentStatus.COMPLETED);
    settledPayment.setBiller(electroCo);
    when(paymentRepository.findById(any(UUID.class)))
        .thenReturn(Optional.of(settledPayment));
    when(billerRepository.findById(any(UUID.class))).thenReturn(Optional.of(electroCo));

    mvc.perform(get("/wallet/transactions").with(jwt().jwt(j -> j.subject(userId.toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].type").value("PAYMENT_SETTLED"))
        .andExpect(jsonPath("$[0].balanceBucket").value("AVAILABLE"))
        .andExpect(jsonPath("$[0].direction").value("DEBIT"))
        .andExpect(jsonPath("$[0].amount").value(352.50))
        .andExpect(jsonPath("$[0].referenceCode").value("PAY-2"))
        .andExpect(jsonPath("$[0].billerName").value("ElectroCo"))
        .andExpect(jsonPath("$[1].type").value("TOP_UP"))
        .andExpect(jsonPath("$[1].billerName").value(org.hamcrest.Matchers.nullValue()))
        .andExpect(jsonPath("$[1].amount").value(500.00))
        .andExpect(jsonPath("$[1].createdAt").value("2026-12-17T09:00:00Z"));
  }

  @Test
  void staffCannotReadHistory() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(wallet());

    mvc.perform(get("/wallet/transactions").with(jwt().jwt(j -> j.subject(userId.toString()))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isForbidden());
  }

  private Wallet wallet() {
    Wallet wallet = new Wallet();
    wallet.setId(walletId);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
    return wallet;
  }
}
