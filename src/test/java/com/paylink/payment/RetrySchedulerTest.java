package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.account.Customer;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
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

class RetrySchedulerTest {

  private final PaymentRepository payments = mock(PaymentRepository.class);
  private final PaymentStatusTransitionRepository transitions =
      mock(PaymentStatusTransitionRepository.class);
  private final BillerAdapterFactory adapterFactory = mock(BillerAdapterFactory.class);
  private final BillerAdapter adapter = mock(BillerAdapter.class);
  private final WalletService walletService = mock(WalletService.class);
  private final ConfigService configService = mock(ConfigService.class);
  private final AuditRecorder auditRecorder = mock(AuditRecorder.class);
  private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

  private MutableClock clock;
  private RetryScheduler scheduler;
  private UUID paymentId;
  private Payment payment;

  @BeforeEach
  void setUp() {
    TransactionTemplate txTemplate =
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

    clock = new MutableClock(Instant.parse("2026-12-09T12:00:00Z"));
    scheduler =
        new RetryScheduler(
            payments,
            transitions,
            adapterFactory,
            walletService,
            configService,
            auditRecorder,
            txTemplate,
            eventPublisher,
            clock);

    paymentId = UUID.randomUUID();
    Customer customer = new Customer();
    customer.setId(UUID.randomUUID());
    customer.setPhoneNumber("01012345678");

    Wallet wallet = new Wallet();
    wallet.setId(UUID.randomUUID());

    Biller biller = new Biller("ElectroCo", "ELECTROCO");
    BillerService service =
        new BillerService(biller, "ELECTRICITY", new BigDecimal("5.00"), new BigDecimal("10000.00"));

    payment = new Payment(PaymentStatus.UNKNOWN);
    payment.setId(paymentId);
    payment.setReferenceCode("PAY-SCHED-1");
    payment.setCustomer(customer);
    payment.setWallet(wallet);
    payment.setBiller(biller);
    payment.setService(service);
    payment.setAmount(new BigDecimal("100.00"));
    payment.setFeeAmount(new BigDecimal("2.50"));
    payment.setTotalAmount(new BigDecimal("102.50"));

    when(configService.get("retry.unknown.delays_minutes")).thenReturn("1,5,15");
    when(configService.getInt("retry.unknown.max_attempts")).thenReturn(3);
    when(payments.findById(paymentId)).thenReturn(Optional.of(payment));
    when(payments.findByIdForUpdate(paymentId)).thenReturn(Optional.of(payment));
    when(payments.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
    when(adapterFactory.getAdapter(biller)).thenReturn(adapter);
  }

  @Test
  void schedulesAttemptsAt1Then5Then15MinutesFromConfigAndStopsAfter3() {
    when(adapter.queryStatus("PAY-SCHED-1"))
        .thenReturn(new BillerResponse("PAY-SCHED-1", null, "UNAVAILABLE", "No answer", false));

    // Initial schedule -> attempt 1 after 1 minute
    Instant attempt1Due = scheduler.schedulePayment(paymentId);
    assertThat(attempt1Due).isEqualTo(Instant.parse("2026-12-09T12:01:00Z"));

    // Attempt 1 due -> NO_ANSWER -> schedules attempt 2 after 5 minutes
    clock.advance(Duration.ofMinutes(1));
    when(payments.findByStatusAndNextRetryAtLessThanEqual(PaymentStatus.UNKNOWN, clock.instant()))
        .thenReturn(List.of(payment));
    scheduler.processDueRetries();
    assertThat(payment.getRetryAttempt()).isEqualTo(1);
    assertThat(payment.getNextRetryAt()).isEqualTo(Instant.parse("2026-12-09T12:06:00Z"));

    // Attempt 2 due -> NO_ANSWER -> schedules attempt 3 after 15 minutes
    clock.advance(Duration.ofMinutes(5));
    when(payments.findByStatusAndNextRetryAtLessThanEqual(PaymentStatus.UNKNOWN, clock.instant()))
        .thenReturn(List.of(payment));
    scheduler.processDueRetries();
    assertThat(payment.getRetryAttempt()).isEqualTo(2);
    assertThat(payment.getNextRetryAt()).isEqualTo(Instant.parse("2026-12-09T12:21:00Z"));

    // Attempt 3 due -> NO_ANSWER -> stops and leaves payment UNKNOWN for reconciliation
    clock.advance(Duration.ofMinutes(15));
    when(payments.findByStatusAndNextRetryAtLessThanEqual(PaymentStatus.UNKNOWN, clock.instant()))
        .thenReturn(List.of(payment));
    scheduler.processDueRetries();
    assertThat(payment.getRetryAttempt()).isEqualTo(3);
    assertThat(payment.getNextRetryAt()).isNull();
    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);

    verify(adapter, times(3)).queryStatus("PAY-SCHED-1");
    verify(adapter, never()).pay(any());
  }

  @Test
  void stopsSchedulingWhenConfirmedOnRetry() {
    UUID holdId = UUID.randomUUID();
    when(walletService.holdIdForPayment(paymentId)).thenReturn(holdId);
    when(adapter.queryStatus("PAY-SCHED-1"))
        .thenReturn(new BillerResponse("PAY-SCHED-1", "EC-OK", "CONFIRMED", "Paid", false));

    scheduler.schedulePayment(paymentId);
    clock.advance(Duration.ofMinutes(1));
    when(payments.findByStatusAndNextRetryAtLessThanEqual(PaymentStatus.UNKNOWN, clock.instant()))
        .thenReturn(List.of(payment));

    scheduler.processDueRetries();

    assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(payment.getNextRetryAt()).isNull();
    verify(walletService).convertHold(holdId);
  }

  private static final class MutableClock extends Clock {
    private Instant now;

    private MutableClock(Instant initial) {
      this.now = initial;
    }

    void advance(Duration duration) {
      now = now.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
