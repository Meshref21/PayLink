package com.paylink.wallet;

import java.math.BigDecimal;

/** Direction of a ledger entry inside its bucket. */
public enum EntryDirection {
  CREDIT,
  DEBIT;

    /** Response of GET /wallet/balance (FR-3): available and held shown separately. */
    public static record BalanceResponse(BigDecimal available, BigDecimal held, String currency) {}

  /** Request body of POST /wallet/topup (FR-4). */
  public static record TopUpRequest(BigDecimal amount, String source) {}
}
