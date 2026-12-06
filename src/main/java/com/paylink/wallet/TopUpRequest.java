package com.paylink.wallet;

import java.math.BigDecimal;

/**
 * Request body of POST /wallet/topup (FR-4).
 */
public record TopUpRequest(BigDecimal amount, String source) {
}
