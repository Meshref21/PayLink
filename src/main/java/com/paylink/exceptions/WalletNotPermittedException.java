package com.paylink.exceptions;

/** Thrown when a staff role (ADMIN/SUPPORT) attempts to hold a wallet. */
public class WalletNotPermittedException extends RuntimeException {

  public WalletNotPermittedException(String message) {
    super(message);
  }
}
