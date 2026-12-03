package com.paylink.exceptions;

/** Thrown when a requested biller, service, or input field does not exist or is hidden. */
public class CatalogNotFoundException extends RuntimeException {

  public CatalogNotFoundException(String message) {
    super(message);
  }
}
