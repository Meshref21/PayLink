package com.paylink.payment;

import com.paylink.ConfigService;
import com.paylink.audit.AuditRecorder;
import com.paylink.wallet.HoldRepository;
import com.paylink.wallet.WalletService;
import com.paylink.biller.BillerAdapterFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Decides WHEN re-query commands run. The plan is stored on the payment
 * (next_retry_at), so a
 * restart loses nothing. Delays and the attempt limit come from ConfigService.
 * After the last attempt the payment stays Unknown and waits for
 * reconciliation:
 * it is never refunded here.
 */
@Component
public class RetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);

    private final PaymentRepository payments;
    private final PaymentStatusTransitionRepository transitions;
    private final BillerAdapterFactory adapterFactory;
    private final AuditRecorder auditRecorder;
    private final ConfigService config;
    private final WalletService walletService;
    private final HoldRepository holdRepository;
    private final IdempotencyRecordRepository idempotencyRecords;
    private final ObjectMapper objectMapper;
    private final PaymentStatusChangeRecorder statusChanges;
    private final Clock clock;
    private final TransactionTemplate txTemplate;

    public RetryScheduler(
            PaymentRepository payments,
            PaymentStatusTransitionRepository transitions,
            BillerAdapterFactory adapterFactory,
            AuditRecorder auditRecorder,
            ConfigService config,
            Clock clock,
            TransactionTemplate txTemplate) {
        this(payments, transitions, adapterFactory, auditRecorder, config,
                null, null, null, null, clock, txTemplate, null);
    }

    @Autowired
    public RetryScheduler(
            PaymentRepository payments,
            PaymentStatusTransitionRepository transitions,
            BillerAdapterFactory adapterFactory,
            AuditRecorder auditRecorder,
            ConfigService config,
            WalletService walletService,
            HoldRepository holdRepository,
            IdempotencyRecordRepository idempotencyRecords,
            ObjectMapper objectMapper,
            Clock clock,
            TransactionTemplate txTemplate,
            PaymentStatusChangeRecorder statusChanges) {
        this.payments = payments;
        this.transitions = transitions;
        this.adapterFactory = adapterFactory;
        this.auditRecorder = auditRecorder;
        this.config = config;
        this.walletService = walletService;
        this.holdRepository = holdRepository;
        this.idempotencyRecords = idempotencyRecords;
        this.objectMapper = objectMapper;
        this.statusChanges = statusChanges;
        this.clock = clock;
        this.txTemplate = txTemplate;
    }

    /**
     * Called when a payment becomes Unknown: plans attempt 1 after the first
     * configured delay.
     */
    public void schedulePayment(UUID paymentId) {
        txTemplate.executeWithoutResult(
                status ->
                        payments.findByIdForUpdate(paymentId)
                                .filter(p -> p.getStatus() == PaymentStatus.UNKNOWN)
                                .ifPresent(
                                        p -> {
                                            if (p.getNextRetryAt() != null
                                                    || p.getRetryAttempts() > 0) {
                                                return;
                                            }
                                            p.setNextRetryAt(
                                                    clock.instant().plus(delayFor(1)));
                                            payments.save(p);
                                        }));
    }

    @Scheduled(fixedDelayString = "${paylink.retry.poll-ms:15000}")
    public void runDueRetries() {
        for (Payment due : payments.findDueForRetry(PaymentStatus.UNKNOWN, clock.instant())) {
            try {
                runAttempt(due.getId(), due.getRetryAttempts() + 1);
            } catch (RuntimeException e) {
                log.warn("Retry bookkeeping failed for payment {}", due.getId(), e);
            }
        }
    }

    /** Runs one re-query immediately for administrative reconciliation/testing. */
    public RetryCommand.Outcome runNow(UUID paymentId, int attempt) {
        if (attempt < 1) {
            throw new IllegalArgumentException("Retry attempt must be at least 1");
        }
        return runAttempt(paymentId, attempt);
    }

    private RetryCommand.Outcome runAttempt(UUID paymentId, int attempt) {
        RetryCommand.Outcome outcome;
        try {
            outcome = new RetryCommand(paymentId, attempt, payments, transitions,
                    adapterFactory, auditRecorder, walletService, holdRepository,
                    config, idempotencyRecords, objectMapper, statusChanges, txTemplate).execute();
        } catch (RuntimeException e) {
            log.warn("Re-query {} of payment {} failed", attempt, paymentId, e);
            outcome = RetryCommand.Outcome.NO_ANSWER; // counts as an attempt, so it can't loop forever
        }

        boolean planNext = outcome == RetryCommand.Outcome.NO_ANSWER
                && attempt < config.getInt("retry.unknown.max_attempts");
        Instant next = planNext ? clock.instant().plus(delayFor(attempt + 1)) : null;

        txTemplate.executeWithoutResult(status -> payments.findById(paymentId).ifPresent(p -> {
            p.setRetryAttempts(attempt);
            p.setNextRetryAt(next); // null = nothing more planned
            payments.save(p);
        }));
        return outcome;
    }

    /**
     * Delay before the given attempt (1-based) from "retry.unknown.delays_minutes",
     * e.g. "1,5,15".
     */
    private Duration delayFor(int attemptNumber) {
        String[] minutes = config.get("retry.unknown.delays_minutes").split(",");
        int index = Math.min(attemptNumber, minutes.length) - 1;
        return Duration.ofMinutes(Long.parseLong(minutes[index].trim()));
    }
}