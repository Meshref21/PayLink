package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.ConfigService;
import com.paylink.account.Agent;
import com.paylink.account.User;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerService;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Hold;
import com.paylink.wallet.HoldRepository;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
    private final BillerAdapterFactory factory = mock(BillerAdapterFactory.class);
    private final BillerAdapter adapter = mock(BillerAdapter.class);
    private final AuditRecorder audit = mock(AuditRecorder.class);
    private final WalletService walletService = mock(WalletService.class);
    private final HoldRepository holds = mock(HoldRepository.class);
    private final ConfigService config = mock(ConfigService.class);
    private final IdempotencyRecordRepository idempotencyRecords =
            mock(IdempotencyRecordRepository.class);
    private final ApplicationEventPublisher eventPublisher =
            mock(ApplicationEventPublisher.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final Hold hold = new Hold();

    private final Biller biller = new Biller("ElectroCo", "ELECTROCO");
    private Payment payment;
    private IdempotencyRecord idempotencyRecord;

    static TransactionTemplate noopTx() {
        return new TransactionTemplate(new PlatformTransactionManager() {
            public TransactionStatus getTransaction(TransactionDefinition d) {
                return new SimpleTransactionStatus();
            }
            public void commit(TransactionStatus s) {}
            public void rollback(TransactionStatus s) {}
        });
    }

    @BeforeEach
    void setUp() {
        payment = new Payment(PaymentStatus.UNKNOWN);
        payment.setId(UUID.randomUUID());
        payment.setReferenceCode("PAY-1");
        payment.setBiller(biller);
        payment.setService(new BillerService(
                biller, "ELECTRICITY", new BigDecimal("1.00"), new BigDecimal("1000.00")));
        payment.setFeeAmount(new BigDecimal("2.50"));
        payment.setAmount(new BigDecimal("100.00"));
        payment.setTotalAmount(new BigDecimal("102.50"));
        User customer = mock(User.class);
        when(customer.getId()).thenReturn(UUID.randomUUID());
        payment.setCustomer(customer);

        hold.setId(UUID.randomUUID());
        hold.setPaymentId(payment.getId());

        idempotencyRecord = new IdempotencyRecord();
        idempotencyRecord.setPaymentId(payment.getId());
        idempotencyRecord.setOriginalResult("{\"stale\":true}");

        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));
        when(payments.findByIdForUpdate(payment.getId())).thenReturn(Optional.of(payment));
        when(factory.getAdapter(biller)).thenReturn(adapter);
        when(holds.findByPaymentId(payment.getId())).thenReturn(Optional.of(hold));
        when(idempotencyRecords.findByPaymentId(payment.getId()))
                .thenReturn(Optional.of(idempotencyRecord));
    }

    private RetryCommand command() {
        return new RetryCommand(payment.getId(), 1, payments, transitions, factory, audit,
                walletService, holds, config, noopTx());
    }

    private RetryCommand commandWithOutcomes() {
        return new RetryCommand(payment.getId(), 1, payments, transitions, factory, audit,
                walletService, holds, config, idempotencyRecords, objectMapper,
                eventPublisher, noopTx());
    }

    private void biller(String status, boolean timedOut) {
        when(adapter.queryStatus("PAY-1"))
                .thenReturn(new BillerResponse("PAY-1", "EC-9", status, "msg", timedOut));
    }

    @Test
    void confirmedMovesUnknownToCompletedAndNeverSendsThePaymentAgain() {
        biller("CONFIRMED", false);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(walletService).convertHold(hold.getId());
        verify(walletService).recordFeeIncome(
                org.mockito.ArgumentMatchers.eq(payment.getId()),
                any(com.paylink.shared.money.Money.class),
                org.mockito.ArgumentMatchers.contains("retried payment"));
        verify(transitions).save(any(PaymentStatusTransition.class));
        verify(audit).record(any(), any(), any(), any(), any());
        verify(adapter, never()).pay(any());
    }

    @Test
    void refusedMovesUnknownToFailedAndRefunded() {
        biller("REFUSED", false);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.REFUSED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(walletService).releaseHold(hold.getId());
        verify(transitions, times(2)).save(any(PaymentStatusTransition.class));
        verify(adapter, never()).pay(any());
    }

    @Test
    void timedOutAnswerReportsNoAnswerAndChangesNothing() {
        biller("TIMED_OUT", true);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.NO_ANSWER);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
        verify(transitions, never()).save(any());
    }

    @Test
    void unavailableAnswerReportsNoAnswerAndChangesNothing() {
        biller("UNAVAILABLE", false);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.NO_ANSWER);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
    }

    @Test
    void paymentThatIsNoLongerUnknownIsSkippedWithoutCallingTheBiller() {
        Payment completed = new Payment(PaymentStatus.COMPLETED);
        completed.setId(payment.getId());
        when(payments.findById(payment.getId())).thenReturn(Optional.of(completed));

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);

        verify(adapter, never()).queryStatus(any());
    }

    @Test
    void runningTheSameCommandTwiceOnlyActsOnce() {
        biller("CONFIRMED", false);
        RetryCommand command = command();

        assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);
        assertThat(command.execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);

        verify(transitions, times(1)).save(any());
        verify(audit, times(1)).record(any(), any(), any(), any(), any());
    }

    @Test
    void callbackThatWinsTheRaceIsRespected() {
        biller("CONFIRMED", false);
        Payment alreadyCompleted = new Payment(PaymentStatus.COMPLETED);
        alreadyCompleted.setId(payment.getId());
        // still Unknown when we first look, Completed by the time we take the lock
        when(payments.findByIdForUpdate(payment.getId())).thenReturn(Optional.of(alreadyCompleted));

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);

        verify(transitions, never()).save(any());
    }

    @Test
    void confirmedReQueryForAgentCreditsCommissionOnceAndAudits() {
        Agent agent = new Agent();
        agent.setId(UUID.randomUUID());
        Wallet agentWallet = new Wallet();
        agentWallet.setId(UUID.randomUUID());
        payment.setAgent(agent);
        when(walletService.walletOfUser(agent.getId())).thenReturn(agentWallet);
        biller("CONFIRMED", false);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);

        verify(walletService, times(1)).creditCommission(
                eq(agentWallet.getId()),
                eq(payment.getId()),
                eq(Money.egp("1.00")),
                contains("Agent commission"));
        verify(audit).record(
                eq("SYSTEM"),
                eq("COMMISSION_CREDITED"),
                anyString(),
                eq("PAYMENT"),
                eq("PAY-1"));
    }

    @Test
    void confirmedReQueryForCustomerCreditsNoCommission() {
        biller("CONFIRMED", false);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);

        verify(walletService, never()).creditCommission(any(), any(), any(), any());
        verify(walletService, never()).walletOfUser(any());
        verify(audit, never()).record(any(), eq("COMMISSION_CREDITED"), any(), any(), any());
    }

    @Test
    void refusedReQueryForAgentCreditsNoCommission() {
        Agent agent = new Agent();
        agent.setId(UUID.randomUUID());
        payment.setAgent(agent);
        biller("REFUSED", false);

        assertThat(command().execute()).isEqualTo(RetryCommand.Outcome.REFUSED);

        verify(walletService, never()).creditCommission(any(), any(), any(), any());
        verify(walletService, never()).walletOfUser(any());
        verify(audit, never()).record(any(), eq("COMMISSION_CREDITED"), any(), any(), any());
    }

    @Test
    void confirmedReQueryRefreshesIdempotencyAndPublishesCompletedOutcome() throws Exception {
        biller("CONFIRMED", false);

        assertThat(commandWithOutcomes().execute()).isEqualTo(RetryCommand.Outcome.CONFIRMED);

        PaymentResponse replayed = objectMapper.readValue(
                idempotencyRecord.getOriginalResult(), PaymentResponse.class);
        assertThat(replayed.state()).isEqualTo(PaymentStatus.COMPLETED);
        verify(idempotencyRecords).save(idempotencyRecord);

        ArgumentCaptor<PaymentOutcomeEvent> event = ArgumentCaptor.forClass(PaymentOutcomeEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().status()).isEqualTo(PaymentStatus.COMPLETED);
        assertThat(event.getValue().paymentId()).isEqualTo(payment.getId());
    }

    @Test
    void refusedReQueryRefreshesIdempotencyPublishesFailedAndAuditsRefund() throws Exception {
        biller("REFUSED", false);

        assertThat(commandWithOutcomes().execute()).isEqualTo(RetryCommand.Outcome.REFUSED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        PaymentResponse replayed = objectMapper.readValue(
                idempotencyRecord.getOriginalResult(), PaymentResponse.class);
        assertThat(replayed.state()).isEqualTo(PaymentStatus.REFUNDED);
        verify(idempotencyRecords).save(idempotencyRecord);

        ArgumentCaptor<PaymentOutcomeEvent> event = ArgumentCaptor.forClass(PaymentOutcomeEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().status()).isEqualTo(PaymentStatus.FAILED);

        verify(audit).record(
                eq("SYSTEM"),
                eq("PAYMENT_REFUNDED"),
                contains("Biller refused on re-query 1"),
                eq("PAYMENT"),
                eq("PAY-1"));
    }

    @Test
    void refusedReQueryRunTwiceReleasesHoldAndRefundsOnlyOnce() {
        biller("REFUSED", false);

        assertThat(commandWithOutcomes().execute()).isEqualTo(RetryCommand.Outcome.REFUSED);
        assertThat(commandWithOutcomes().execute()).isEqualTo(RetryCommand.Outcome.SKIPPED);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(walletService, times(1)).releaseHold(hold.getId());
        verify(audit, times(1)).record(
                eq("SYSTEM"), eq("PAYMENT_REFUNDED"), anyString(), eq("PAYMENT"), eq("PAY-1"));
    }
}