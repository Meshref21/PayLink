package com.paylink.wallet;

import java.math.BigDecimal;

/**
 * Response of GET /wallet/balance (FR-3): available and held shown separately.
 */
public record BalanceResponse(BigDecimal available, BigDecimal held, String currency) {
}
