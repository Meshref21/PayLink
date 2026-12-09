package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paylink.ConfigService;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetrySchedulerTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final PaymentStatusTransitionRepository transitions =
            mock(PaymentStatusTransitionRepository.class);
    private final BillerAdapterFactory factory = mock(BillerAdapterFactory.class);
    private final BillerAdapter adapter = mock(BillerAdapter.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final ConfigService config = mock(ConfigService.class);

    private final Biller biller = new Biller("ElectroCo", "ELECTROCO");
    private Payment payment;
    private RetryScheduler scheduler;

    @BeforeEach
    void setUp() {
        payment = new Payment(PaymentStatus.UNKNOWN);
        payment.setId(UUID.randomUUID());
        payment.setReferenceCode("PAY-1");
        payment.setBiller(biller);

        when(config.get("retry.unknown.delays_minutes")).thenReturn("1,5,15");
        when(config.getInt("retry.unknown.max_attempts")).thenReturn(3);
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));
        when(payments.findByIdForUpdate(payment.getId())).thenReturn(Optional.of(payment));
        when(payments.findDueForRetry(eq(PaymentStatus.UNKNOWN), eq(NOW)))
                .thenReturn(List.of(payment));
        when(factory.getAdapter(biller)).thenReturn(adapter);

        scheduler = new RetryScheduler(payments, transitions, factory, audit, config,
                Clock.fixed(NOW, ZoneOffset.UTC), RetryCommandTest.noopTx());
    }

    private void billerAnswers(String status, boolean timedOut) {
        when(adapter.queryStatus("PAY-1"))
                .thenReturn(new BillerResponse("PAY-1", "EC-9", status, "msg", timedOut));
    }

    @Test
    void schedulePaymentPlansTheFirstAttemptAfterOneMinute() {
        scheduler.schedulePayment(payment.getId());

        assertThat(payment.getNextRetryAt()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
        assertThat(payment.getRetryAttempts()).isZero();
    }

    @Test
    void schedulingTwiceKeepsTheFirstPlan() {
        scheduler.schedulePayment(payment.getId());
        Instant first = payment.getNextRetryAt();

        scheduler.schedulePayment(payment.getId());

        assertThat(payment.getNextRetryAt()).isEqualTo(first);
    }

    @ParameterizedTest
    @CsvSource({"0,5", "1,15"})
    void noAnswerPlansTheNextAttemptWithTheConfiguredDelay(int attemptsSoFar, long nextDelayMinutes) {
        payment.setRetryAttempts(attemptsSoFar);
        payment.setNextRetryAt(NOW);
        billerAnswers("TIMED_OUT", true);

        scheduler.runDueRetries();

        assertThat(payment.getRetryAttempts()).isEqualTo(attemptsSoFar + 1);
        assertThat(payment.getNextRetryAt()).isEqualTo(NOW.plus(Duration.ofMinutes(nextDelayMinutes)));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
    }

    @Test
    void afterTheThirdNoAnswerItStopsAndStaysUnknown() {
        payment.setRetryAttempts(2);
        payment.setNextRetryAt(NOW);
        billerAnswers("TIMED_OUT", true);

        scheduler.runDueRetries();

        assertThat(payment.getRetryAttempts()).isEqualTo(3);
        assertThat(payment.getNextRetryAt()).isNull();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN); // never refunded here
    }

    @Test
    void aConfirmationCompletesThePaymentAndClearsThePlan() {
        payment.setRetryAttempts(1);
        payment.setNextRetryAt(NOW);
        billerAnswers("CONFIRMED", false);

        scheduler.runDueRetries();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(payment.getNextRetryAt()).isNull();
    }

    @Test
    void anAdapterErrorCountsAsNoAnswer() {
        payment.setNextRetryAt(NOW);
        when(adapter.queryStatus(any())).thenThrow(new IllegalStateException("boom"));

        scheduler.runDueRetries();

        assertThat(payment.getRetryAttempts()).isEqualTo(1);
        assertThat(payment.getNextRetryAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
    }
}