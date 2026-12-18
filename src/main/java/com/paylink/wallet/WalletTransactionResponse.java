package com.paylink.wallet;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One line of the customer's transaction history (FR-3): an immutable view of a
 * ledger entry, newest first. Every top-up, payment charge, hold movement, fee,
 * commission and refund appears here, in every payment state.
 */
public record WalletTransactionResponse(
        Instant createdAt,
        String type,
        String balanceBucket,
        String direction,
        BigDecimal amount,
        String currency,
        String referenceCode,
        String billerName,
        String description) {
}
