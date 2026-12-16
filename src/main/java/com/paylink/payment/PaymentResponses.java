package com.paylink.payment;

import com.paylink.payment.dto.PaymentResponse;
import com.paylink.shared.money.Money;

/**
 * Builds the client-facing {@link PaymentResponse} from a {@link Payment}. Shared so the
 * synchronous/callback paths in {@link PaymentOrchestrator} and the re-query path in
 * {@link RetryCommand} (including the idempotency replay refresh) always return the same
 * shape.
 */
final class PaymentResponses {

    private PaymentResponses() {
    }

    static PaymentResponse of(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getReferenceCode(),
                payment.getBiller().getCode(),
                payment.getService().getType(),
                payment.getAmount(),
                payment.getFeeAmount(),
                payment.getTotalAmount(),
                Money.EGP,
                payment.getStatus(),
                payment.getCreatedAt(),
                payment.getStatus() == PaymentStatus.UNKNOWN
                        ? "Payment is being processed"
                        : null);
    }
}
