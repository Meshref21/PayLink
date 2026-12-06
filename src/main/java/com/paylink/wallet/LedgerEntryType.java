package com.paylink.wallet;

/** Business meaning of a ledger entry (ERD: ledger_entries.entry_type). */
public enum LedgerEntryType {
  TOP_UP,
  HOLD_PLACED,
  HOLD_RELEASED,
  HOLD_CONVERTED,
  PAYMENT_SETTLED,
  REFUND,
  COMMISSION,
  FEE_INCOME
}
