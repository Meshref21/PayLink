package com.paylink.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Side effects of a final payment outcome: refreshing the stored idempotency response and
 * publishing the customer notification event.
 *
 * <p>Wave 5 Tasks 2 and 3: a re-query or a late callback can resolve a payment long after
 * the client received its original response, so both the cached idempotency result and
 * the notification must follow the final state. Notification publishing is best-effort: a
 * notification problem must never roll back the money movement, so failures are logged
 * here (and the notification listener itself swallows its own errors).</p>
 */
final class PaymentOutcomeRecorder {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentOutcomeRecorder.class);

    private final IdempotencyRecordRepository idempotencyRecords;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    PaymentOutcomeRecorder(
            IdempotencyRecordRepository idempotencyRecords,
            ObjectMapper objectMapper,
            ApplicationEventPublisher eventPublisher) {
        this.idempotencyRecords = idempotencyRecords;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Rewrites the cached idempotency response so a client replaying the original
     * {@code Idempotency-Key} sees the final state instead of the stale in-progress one.
     */
    void updateIdempotency(Payment payment) {
        if (idempotencyRecords == null || objectMapper == null) {
            return;
        }
        idempotencyRecords.findByPaymentId(payment.getId()).ifPresent(record -> {
            try {
                record.setOriginalResult(
                        objectMapper.writeValueAsString(PaymentResponses.of(payment)));
                idempotencyRecords.save(record);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Failed to serialize payment response", e);
            }
        });
    }

    /**
     * Publishes the outcome event carrying {@code notificationStatus}. A refunded payment
     * is announced to the customer as {@code FAILED} (Wave 5 Task 3, Option A): the
     * customer sees the failure and finds the money back in their wallet, and no separate
     * REFUNDED message template is required.
     */
    void publishOutcome(Payment payment, PaymentStatus notificationStatus, String reason) {
        if (eventPublisher == null) {
            return;
        }
        try {
            eventPublisher.publishEvent(new PaymentOutcomeEvent(
                    payment.getId(),
                    payment.getCustomer().getId(),
                    payment.getCustomer().getPhoneNumber(),
                    payment.getCustomer().getEmail(),
                    payment.getReferenceCode(),
                    payment.getBiller().getCode(),
                    payment.getTotalAmount(),
                    notificationStatus,
                    reason));
        } catch (RuntimeException e) {
            LOGGER.error("Could not publish outcome event for payment {}",
                    payment.getId(), e);
        }
    }
}
