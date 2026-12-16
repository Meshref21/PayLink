package com.paylink.exceptions;

/** Thrown when a referenced refund request cannot be found. */
public class RefundRequestNotFoundException extends RuntimeException {

  public RefundRequestNotFoundException(String message) {
    super(message);
  }
}
