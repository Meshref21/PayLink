package com.paylink.wallet;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Response item of GET /wallet/transactions (FR-3): one immutable ledger movement for the user's
 * wallet, ordered newest first.
 */
public record WalletTransactionResponse(
    UUID id,
    String referenceCode,
    LedgerEntryType entryType,
    BalanceBucket balanceBucket,
    EntryDirection direction,
    BigDecimal amount,
    String currency,
    UUID paymentId,
    String description,
    Instant createdAt) {

  static WalletTransactionResponse from(LedgerEntry entry) {
    return new WalletTransactionResponse(
        entry.getId(),
        entry.getReferenceCode(),
        entry.getEntryType(),
        entry.getBalanceBucket(),
        entry.getDirection(),
        entry.getAmount(),
        entry.getCurrency(),
        entry.getPaymentId(),
        entry.getDescription(),
        entry.getCreatedAt());
  }
}
