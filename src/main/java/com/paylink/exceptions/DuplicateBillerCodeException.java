package com.paylink.exceptions;

/** Thrown when creating a biller with a code that already exists. */
public class DuplicateBillerCodeException extends RuntimeException {

  public DuplicateBillerCodeException(String message) {
    super(message);
  }
}
