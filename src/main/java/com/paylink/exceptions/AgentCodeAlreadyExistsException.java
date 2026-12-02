package com.paylink.exceptions;

/** Thrown when registering an agent with an agent code that already exists. */
public class AgentCodeAlreadyExistsException extends RuntimeException {

  public AgentCodeAlreadyExistsException(String message) {
    super(message);
  }
}
