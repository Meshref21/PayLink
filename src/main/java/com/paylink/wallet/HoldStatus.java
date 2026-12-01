package com.paylink.wallet;

/** Lifecycle of a hold (ERD: holds.status). */
public enum HoldStatus {
  ACTIVE,
  RELEASED,
  CONVERTED
}
