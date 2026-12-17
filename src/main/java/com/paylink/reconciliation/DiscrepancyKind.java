package com.paylink.reconciliation;

/** Classification of a discrepancy between PayLink payments and a biller settlement file. */
public enum DiscrepancyKind {
  MISSING_ON_BILLER,
  MISSING_ON_PAYLINK,
  STATUS_MISMATCH,
  AMOUNT_MISMATCH
}
