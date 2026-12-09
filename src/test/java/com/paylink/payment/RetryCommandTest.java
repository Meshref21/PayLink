package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.Agent;
import com.paylink.account.Customer;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Wallet;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class RetryCommandTest {

  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final PaymentStatusTransitionRepository transitions =
      mock(PaymentStatusTransitionRepository.class);
  private final BillerAdapterFactory adapterFactory = mock(BillerAdapterFactory.class);
  private final BillerAdapter adapter = mock(BillerAdapter.class);
  private final com.paylink.wallet.WalletService walletService =
      mock(com.paylink.wallet.WalletService.class);
  private final ConfigService configService = mock(ConfigService.class);
  private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

  private TransactionTemplate txTemplate;
  private UUID paymentId;
  private UUID holdId;
  private UUID walletId;
  private Payment payment;

  @BeforeEach
  void setUp() {
    txTemplate =
        new TransactionTemplate(
            new PlatformTransactionManager() {
              @Override
              public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
              }

              @Override
              public void commit(TransactionStatus status) {}

              @Override
              public void rollback(TransactionStatus status) {}
            });

    paymentId = UUID.randomUUID();
    holdId = UUID.randomUUID();
    walletId = UUID.randomUUID();

    Customer customer = new Customer();
    customer.setId(UUID.randomUUID());
    customer.setPhoneNumber("01012345678");

    Wallet wallet = new Wallet();
    wallet.setId(walletId);

    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    BillerService service =
        new BillerService(biller, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("10000.00"));

    payment = new Payment(PaymentStatus.UNKNOWN);
    payment.setId(paymentId);
    payment.setReferenceCode("PAY-RETRY-1");
    payment.setCustomer(customer);
    payment.setWallet(wallet);
    payment.setBiller(biller);
    payment.setService(service);
    payment.setAmount(new BigDecimal("100.00"));
    payment.setFeeAmount(new BigDecimal("2.50"));
    payment.setTotalAmount(new BigDecimal("102.50"));
    payment.setNextRetryAt(Instant.parse("2026-12-09T12:01:00Z"));

    when(payments.findById(paymentId)).thenReturn(Optional.of(payment));
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
    when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
    when(adapterFactory.getAdapter(biller)).thenReturn(adapter);
    when(walletService.holdIdForPayment(paymentId)).thenReturn(holdId);
    when(configService.getDecimal("commission.agent.percentage"))
        .thenReturn(new BigDecimal("0.40"));
  }

  @Test
  void doesNothingWhenPaymentIsNoLongerUnknown() {
    Payment completed = new Payment(PaymentStatus.COMPLETED);
    completed.setId(paymentId);
    when(payments.findById(paymentId)).thenReturn(Optional.of(completed));

    RetryCommand command = command(1);
    assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);

    verifyNoInteractions(adapterFactory, adapter, walletService, transitions, auditRecorder);
  }

  @Test
  void confirmedRequeryTransitionsUnknownToCompletedWithoutCallingPayAndIsSafeToRunTwice() {
    when(adapter.queryStatus("PAY-RETRY-1"))
        .thenReturn(new BillerResponse("PAY-RETRY-1", "EC-777", "CONFIRMED", "Paid", false));

    RetryCommand command = command(1);
    assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(payment.getNextRetryAt()).isNull();

    // Running the same command a second time skips safely with no duplicate charges or transitions.
    assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);

    verify(adapter, times(1)).queryStatus("PAY-RETRY-1");
    verify(adapter, never()).pay(any());
    verify(walletService, times(1)).convertHold(holdId);
    verify(walletService, times(1))
        .recordFeeIncome(eq(paymentId), eq(Money.egp("2.50")), any());
    verify(transitions, times(1)).save(any(PaymentStatusTransition.class));
    verify(eventPublisher, times(1)).publishEvent(any(PaymentOutcomeEvent.class));
  }

  @Test
  void confirmedRequeryCreditsAgentCommissionWhenAgentInitiatedPayment() {
    Agent agent = new Agent();
    agent.setId(UUID.randomUUID());
    agent.setPhoneNumber("01022223333");
    payment.setCustomer(agent);
    payment.setAgent(agent);

    when(adapter.queryStatus("PAY-RETRY-1"))
        .thenReturn(new BillerResponse("PAY-RETRY-1", "EC-778", "CONFIRMED", "Paid", false));

    assertThat(command(2).execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);

    verify(walletService).creditCommission(eq(walletId), eq(paymentId), eq(Money.egp("1.00")), any());
  }

  @Test
  void refusedRequeryTransitionsUnknownToFailedWithoutCallingPay() {
    when(adapter.queryStatus("PAY-RETRY-1"))
        .thenReturn(new BillerResponse("PAY-RETRY-1", null, "REFUSED", "Rejected", false));

    assertThat(command(1).execute()).isEqualTo(RetryCommand.Outcome.REFUSED);
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
    assertThat(payment.getNextRetryAt()).isNull();

    verify(adapter).queryStatus("PAY-RETRY-1");
    verify(adapter, never()).pay(any());
    verify(walletService, never()).convertHold(any());
    verify(transitions).save(any(PaymentStatusTransition.class));
    verify(eventPublisher).publishEvent(any(PaymentOutcomeEvent.class));
  }

  @Test
  void noAnswerReportsNoAnswerAndIsIdempotentForSameAttempt() {
    when(adapter.queryStatus("PAY-RETRY-1"))
        .thenReturn(new BillerResponse("PAY-RETRY-1", null, "TIMED_OUT", "Timed out", true));

    RetryCommand command = command(1);
    assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.NO_ANSWER);
    assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.NO_ANSWER);

    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
    assertThat(payment.getRetryAttempt()).isEqualTo(1);
    verify(adapter, never()).pay(any());
    verifyNoInteractions(walletService, transitions);
  }

  @Test
  void raceWhereCallbackCompletesBeforeLockSkipsWithoutDoubleFinalizing() {
    Payment staleSnapshot = new Payment(PaymentStatus.UNKNOWN);
    staleSnapshot.setId(paymentId);
    staleSnapshot.setReferenceCode("PAY-RETRY-1");
    staleSnapshot.setBiller(payment.getBiller());

    Payment completedByCallback = new Payment(PaymentStatus.COMPLETED);
    completedByCallback.setId(paymentId);
    completedByCallback.setNextRetryAt(Instant.parse("2026-12-09T12:01:00Z"));

    when(payments.findById(paymentId)).thenReturn(Optional.of(staleSnapshot));
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(completedByCallback));
    when(adapter.queryStatus("PAY-RETRY-1"))
        .thenReturn(new BillerResponse("PAY-RETRY-1", "EC-RACE", "CONFIRMED", "Paid", false));

    assertThat(command(1).execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);
    assertThat(completedByCallback.getNextRetryAt()).isNull();
    verifyNoInteractions(walletService, transitions, eventPublisher);
  }

  private RetryCommand command(int attempt) {
    return new RetryCommand(
        paymentId,
        attempt,
        payments,
        transitions,
        adapterFactory,
        walletService,
        configService,
        auditRecorder,
        txTemplate,
        eventPublisher);
  }
}
