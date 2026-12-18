package com.paylink.wallet;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One line of the customer's transaction history (FR-3): an immutable view of a
 * ledger entry, newest first. Every top-up, payment charge, hold movement, fee,
 * commission and refund appears here, in every payment state.
 */
@Schema(description = "Wallet ledger transaction history item")
public record WalletTransactionResponse(
    @Schema(description = "UTC timestamp", example = "2026-12-18T12:00:00Z") Instant createdAt,
    @Schema(description = "Ledger entry type", example = "HOLD_PLACED") String type,
    @Schema(description = "Balance bucket", example = "AVAILABLE") String balanceBucket,
    @Schema(description = "Entry direction", example = "DEBIT") String direction,
    @Schema(
            description = "Amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "253.00")
        BigDecimal amount,
    @Schema(description = "ISO-4217 currency", example = "EGP") String currency,
    @Schema(
            description = "Ledger reference code",
            example = "LE-3fa85f64-5717-4562-b3fc-2c963f66afa6")
        String referenceCode,
    @Schema(
            description = "Biller name for payment entries, null for top-ups",
            types = {"string", "null"},
            example = "ElectroCo")
        String billerName,
    @Schema(description = "Ledger entry description", example = "Hold for payment")
        String description) {}
