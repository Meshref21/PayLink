package com.paylink.wallet;

import java.math.BigDecimal;

/**
 * Response of POST /wallet/topup: ledger reference and the resulting balance.
 */
public record TopUpResponse(String referenceCode, BigDecimal amount, BigDecimal newBalance) {
}
