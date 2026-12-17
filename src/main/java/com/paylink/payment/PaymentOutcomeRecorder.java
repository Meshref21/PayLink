package com.paylink.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Refreshes the stored idempotency response after a payment outcome.
 *
 * <p>Wave 5 Tasks 2 and 3: a re-query or a late callback can resolve a payment long after
 * the client received its original response, so the cached idempotency result must follow
 * the final state. Side effects are delivered through the transactional outbox.</p>
 */
final class PaymentOutcomeRecorder {

    private final IdempotencyRecordRepository idempotencyRecords;
    private final ObjectMapper objectMapper;

    PaymentOutcomeRecorder(
            IdempotencyRecordRepository idempotencyRecords,
            ObjectMapper objectMapper) {
        this.idempotencyRecords = idempotencyRecords;
        this.objectMapper = objectMapper;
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

}
