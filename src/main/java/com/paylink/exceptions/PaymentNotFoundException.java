package com.paylink.exceptions;

/** Thrown when a referenced payment record cannot be found. */
public class PaymentNotFoundException extends RuntimeException {

  public PaymentNotFoundException(String message) {
    super(message);
  }
}
