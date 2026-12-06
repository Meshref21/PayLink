package com.paylink.exceptions;

/** Thrown when an Idempotency-Key is reused with different parameters or while in progress. */
public class IdempotencyConflictException extends RuntimeException {

  public IdempotencyConflictException(String message) {
    super(message);
  }
}
