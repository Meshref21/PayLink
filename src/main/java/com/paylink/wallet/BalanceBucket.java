package com.paylink.wallet;

/**
 * Which balance a ledger entry applies to. Every money movement touches exactly one
 * bucket: a hold debits AVAILABLE and credits HELD in the same transaction.
 */
public enum BalanceBucket {
  AVAILABLE,
  HELD
}
