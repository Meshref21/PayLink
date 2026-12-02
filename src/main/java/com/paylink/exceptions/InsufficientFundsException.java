package com.paylink.exceptions;

/** Thrown when a hold would take the available balance below zero (hard case 4). */
public class InsufficientFundsException extends RuntimeException {

  public InsufficientFundsException(String message) {
    super(message);
  }
}
