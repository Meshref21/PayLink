package com.paylink.api;

import com.paylink.account.AccountAlreadyExistsException;
import com.paylink.account.InvalidCredentialsException;
import com.paylink.wallet.InsufficientFundsException;
import com.paylink.wallet.InvalidSessionException;
import com.paylink.wallet.WalletNotFoundException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps domain exceptions to HTTP status codes with a clear JSON error body. */
@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(InvalidCredentialsException.class)
  public ResponseEntity<Map<String, String>> unauthorized(InvalidCredentialsException e) {
    return status(HttpStatus.UNAUTHORIZED, e.getMessage());
  }

  @ExceptionHandler(InvalidSessionException.class)
  public ResponseEntity<Map<String, String>> session(InvalidSessionException e) {
    return status(HttpStatus.UNAUTHORIZED, e.getMessage());
  }

  @ExceptionHandler({WalletNotFoundException.class})
  public ResponseEntity<Map<String, String>> notFound(RuntimeException e) {
    return status(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(AccountAlreadyExistsException.class)
  public ResponseEntity<Map<String, String>> conflict(RuntimeException e) {
    return status(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
  public ResponseEntity<Map<String, String>> badRequest(RuntimeException e) {
    return status(HttpStatus.BAD_REQUEST, e.getMessage());
  }

  @ExceptionHandler(InsufficientFundsException.class)
  public ResponseEntity<Map<String, String>> unprocessable(InsufficientFundsException e) {
    return status(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
  }

  private ResponseEntity<Map<String, String>> status(HttpStatus code, String message) {
    return ResponseEntity.status(code).body(Map.of("error", message));
  }
}
