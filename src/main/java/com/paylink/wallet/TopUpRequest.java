package com.paylink.wallet;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** Request body of POST /wallet/topup (FR-4). */
@Schema(description = "Wallet top-up request payload")
public record TopUpRequest(
    @Schema(
            description = "Positive top-up amount (EGP, exact decimal, 2 places)",
            type = "number",
            example = "1000.00")
        BigDecimal amount,
    @Schema(description = "Funding source label (e.g. card, bank_transfer, cash)", example = "card")
        String source) {}
