package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.ConfigService;
import com.paylink.account.AccountStatus;
import com.paylink.account.Customer;
import com.paylink.account.UserRepository;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerService;
import com.paylink.fees.FeeService;
import com.paylink.fraud.FraudResult;
import com.paylink.fraud.FraudRuleChain;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Hold;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.WalletStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * QA4 (resilience): an outage at one biller must not stop or corrupt payments to
 * other billers. A refusing adapter only fails (and refunds) its own payment; the
 * healthy biller's payment completes untouched.
 */
class PaymentOrchestratorResilienceTest {

  private final BillerCatalogService catalog = mock(BillerCatalogService.class);
  private final BillerAdapterFactory factory = mock(BillerAdapterFactory.class);
  private final UserRepository users = mock(UserRepository.class);
  private final WalletService walletService = mock(WalletService.class);
  private final FeeService feeService = mock(FeeService.class);
  private final ConfigService configService = mock(ConfigService.class);
  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final PaymentStatusTransitionRepository transitions =
      mock(PaymentStatusTransitionRepository.class);
  private final BillInquiryRepository inquiries = mock(BillInquiryRepository.class);
  private final IdempotencyRecordRepository idempotencyRecords =
      mock(IdempotencyRecordRepository.class);
  private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
  private final FraudRuleChain fraudChain = mock(FraudRuleChain.class);

  private final BillerAdapter healthyAdapter = mock(BillerAdapter.class);
  private final BillerAdapter brokenAdapter = mock(BillerAdapter.class);

  private PaymentOrchestrator orchestrator;
  private Wallet wallet;
  private BillerService aquaCoService;
  private BillerService electroCoService;

  private final UUID aquaPaymentId = UUID.randomUUID();
  private final UUID electroPaymentId = UUID.randomUUID();
  private final UUID aquaHoldId = UUID.randomUUID();
  private final UUID electroHoldId = UUID.randomUUID();
  private final Map<UUID, Payment> managedById = new HashMap<>();

  @BeforeEach
  void setUp() {
    PlatformTransactionManager noopTxManager = new PlatformTransactionManager() {
      @Override
      public TransactionStatus getTransaction(TransactionDefinition definition) {
        return new SimpleTransactionStatus();
      }

      @Override
      public void commit(TransactionStatus status) {
      }

      @Override
      public void rollback(TransactionStatus status) {
      }
    };
    orchestrator = new PaymentOrchestrator(
        catalog, factory, users, walletService, feeService, configService,
        payments, transitions, inquiries, idempotencyRecords, auditRecorder,
        fraudChain, new TransactionTemplate(noopTxManager), new ObjectMapper(),
        Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC), null);

    Customer customer = new Customer();
    customer.setVerificationLevel(com.paylink.account.VerificationLevel.BASIC);
    customer.setStatus(AccountStatus.ACTIVE);
    wallet = new Wallet();
    wallet.setId(UUID.randomUUID());
    wallet.setCurrency(Money.EGP);
    wallet.setStatus(WalletStatus.ACTIVE);

    Biller electroCo = new Biller("ElectroCo", "ELECTROCO");
    Biller aquaCo = new Biller("AquaCo", "AQUACO");
    electroCoService = new BillerService(
        electroCo, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("10000.00"));
    aquaCoService = new BillerService(
        aquaCo, "WATER", new BigDecimal("5.00"), new BigDecimal("10000.00"));

    when(users.findById(any(UUID.class))).thenReturn(Optional.of(customer));
    when(walletService.walletOfUser(any(UUID.class))).thenReturn(wallet);
    when(catalog.requireActiveService(electroCoService.getId())).thenReturn(electroCoService);
    when(catalog.requireActiveService(aquaCoService.getId())).thenReturn(aquaCoService);
    when(catalog.requiredFieldsOf(any(UUID.class))).thenReturn(List.of());
    when(factory.getAdapter(electroCo)).thenReturn(healthyAdapter);
    when(factory.getAdapter(aquaCo)).thenReturn(brokenAdapter);
    when(fraudChain.check(any(Payment.class))).thenReturn(FraudResult.pass());
    when(feeService.feeFor(any(UUID.class), any(Money.class))).thenReturn(Money.egp("2.50"));

    // Broken biller: inquiry works, payment is refused (QA4 outage mode).
    when(brokenAdapter.inquire(any())).thenReturn(new BillerResponse(
        "AQ-INQ", null, "UNPAID", "Due 80.00 EGP", false, Money.egp("80.00")));
    when(brokenAdapter.pay(any())).thenReturn(new BillerResponse(
        "AQ-PAY", null, "REFUSED", "AquaCo refused the payment", false));
    // Healthy biller: confirms immediately.
    when(healthyAdapter.inquire(any())).thenReturn(new BillerResponse(
        "EL-INQ", null, "UNPAID", "Due 100.00 EGP", false, Money.egp("100.00")));
    when(healthyAdapter.pay(any())).thenReturn(new BillerResponse(
        "EL-PAY", "EC-777", "CONFIRMED", "paid", false));

    when(walletService.getAvailableBalance(wallet.getId())).thenReturn(Money.egp("10000.00"));
    when(walletService.holdFunds(eq(wallet.getId()), eq(aquaPaymentId), any(Money.class)))
        .thenReturn(hold(aquaHoldId));
    when(walletService.holdFunds(eq(wallet.getId()), eq(electroPaymentId), any(Money.class)))
        .thenReturn(hold(electroHoldId));
    when(idempotencyRecords.saveAndFlush(any(IdempotencyRecord.class)))
        .thenAnswer(inv -> inv.getArgument(0));

    // Persisted payments get their id from the biller service they belong to, so each
    // payment can be resolved independently by the payment lock.
    when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> {
      Payment saved = inv.getArgument(0);
      if (saved.getId() == null) {
        saved.setId("WATER".equals(saved.getService().getType())
            ? aquaPaymentId
            : electroPaymentId);
      }
      managedById.put(saved.getId(), saved);
      return saved;
    });
    when(payments.findById(any(UUID.class))).thenAnswer(
        inv -> Optional.ofNullable(managedById.get((UUID) inv.getArgument(0))));
  }

  private Hold hold(UUID id) {
    Hold hold = new Hold();
    hold.setId(id);
    hold.setWallet(wallet);
    return hold;
  }

  @Test
  void brokenBillerFailsOnlyItsOwnPaymentAndTheHealthyBillerStillCompletes() {
    PaymentResponse refused = orchestrator.payBill(
        UUID.randomUUID(),
        new CreatePaymentRequest(
            aquaCoService.getId(),
            new BigDecimal("80.00"),
            Map.of("meterNumber", "AQ-1", "accountNumber", "ACC-1")),
        "idem-aqua");

    assertThat(refused.state()).isEqualTo(PaymentStatus.REFUNDED);
    verify(walletService).releaseHold(aquaHoldId);
    verify(walletService, never()).convertHold(aquaHoldId);

    PaymentResponse completed = orchestrator.payBill(
        UUID.randomUUID(),
        new CreatePaymentRequest(
            electroCoService.getId(),
            new BigDecimal("100.00"),
            Map.of("meterNumber", "EL-1001")),
        "idem-electro");

    assertThat(completed.state()).isEqualTo(PaymentStatus.COMPLETED);
    verify(walletService).convertHold(electroHoldId);
    verify(walletService, never()).releaseHold(electroHoldId);

    // Both payments reached the fraud chain independently: the outage did not
    // consume or block the healthy biller's turn.
    verify(fraudChain, times(2)).check(any(Payment.class));
  }
}
