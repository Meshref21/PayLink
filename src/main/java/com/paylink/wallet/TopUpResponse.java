package com.paylink.wallet;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** Response of POST /wallet/topup: ledger reference and the resulting balance. */
@Schema(description = "Wallet top-up confirmation")
public record TopUpResponse(
    @Schema(
            description = "Ledger entry reference code",
            example = "LE-3fa85f64-5717-4562-b3fc-2c963f66afa6")
        String referenceCode,
    @Schema(
            description = "Topped-up amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "1000.00")
        BigDecimal amount,
    @Schema(
            description = "Resulting available wallet balance (EGP, exact decimal, 2 places)",
            type = "number",
            example = "1000.00")
        BigDecimal newBalance) {}
