package com.paylink.wallet;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** Response of GET /wallet/balance (FR-3): available and held shown separately. */
@Schema(description = "Wallet balance breakdown in EGP")
public record BalanceResponse(
    @Schema(
            description = "Available balance (EGP, exact decimal, 2 places)",
            type = "number",
            example = "1000.00")
        BigDecimal available,
    @Schema(
            description =
                "Funds currently held for in-flight payments (EGP, exact decimal, 2 places)",
            type = "number",
            example = "50.00")
        BigDecimal held,
    @Schema(description = "ISO-4217 wallet currency", example = "EGP") String currency) {}
