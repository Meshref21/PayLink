package com.paylink.exceptions;

/** Thrown when a wallet operation references a wallet that does not exist. */
public class WalletNotFoundException extends RuntimeException {

  public WalletNotFoundException(String message) {
    super(message);
  }
}
