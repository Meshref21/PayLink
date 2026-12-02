package com.paylink.exceptions;

/** Thrown when login fails (unknown phone or wrong password). */
public class InvalidCredentialsException extends RuntimeException {

  public InvalidCredentialsException(String message) {
    super(message);
  }
}
