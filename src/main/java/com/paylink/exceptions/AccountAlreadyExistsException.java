package com.paylink.exceptions;

/** Thrown when registering with a phone number that already has an account. */
public class AccountAlreadyExistsException extends RuntimeException {

  public AccountAlreadyExistsException(String message) {
    super(message);
  }
}
