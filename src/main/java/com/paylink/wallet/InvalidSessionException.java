package com.paylink.wallet;

/** Thrown when a request carries no valid session token. */
public class InvalidSessionException extends RuntimeException {

  public InvalidSessionException(String message) {
    super(message);
  }
}
