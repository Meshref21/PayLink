package com.paylink.exceptions;

import com.paylink.payment.IllegalPaymentTransitionException;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Maps domain exceptions to HTTP status codes with a clear JSON error body. */
@RestControllerAdvice
public class ApiExceptionHandler {

  @ExceptionHandler(InvalidCredentialsException.class)
  public ResponseEntity<Map<String, String>> unauthorized(InvalidCredentialsException e) {
    return status(HttpStatus.UNAUTHORIZED, e.getMessage());
  }

  @ExceptionHandler({
    WalletNotFoundException.class,
    CatalogNotFoundException.class,
    PaymentNotFoundException.class,
    SupportAccountNotFoundException.class
  })
  public ResponseEntity<Map<String, String>> notFound(RuntimeException e) {
    return status(HttpStatus.NOT_FOUND, e.getMessage());
  }

  @ExceptionHandler(SupportActionNotPermittedException.class)
  public ResponseEntity<Map<String, String>> forbidden(SupportActionNotPermittedException e) {
    return status(HttpStatus.FORBIDDEN, e.getMessage());
  }

  @ExceptionHandler({
    AccountAlreadyExistsException.class,
    AgentCodeAlreadyExistsException.class,
    DuplicateBillerCodeException.class,
    DuplicateSettlementReportException.class,
    IllegalPaymentTransitionException.class,
    IdempotencyConflictException.class
  })
  public ResponseEntity<Map<String, String>> conflict(RuntimeException e) {
    return status(HttpStatus.CONFLICT, e.getMessage());
  }

  @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
  public ResponseEntity<Map<String, String>> badRequest(RuntimeException e) {
    return status(HttpStatus.BAD_REQUEST, e.getMessage());
  }

  /** Maps Jakarta Bean Validation request-body errors to 400 Bad Request. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Map<String, String>> validationError(MethodArgumentNotValidException e) {
    String message =
        e.getBindingResult().getFieldErrors().stream()
            .map(err -> err.getField() + ": " + err.getDefaultMessage())
            .collect(Collectors.joining("; "));
    return status(HttpStatus.BAD_REQUEST, message.isEmpty() ? "Validation failed" : message);
  }

  /** Maps constraint violations and malformed JSON payloads to 400 Bad Request. */
  @ExceptionHandler({
    ConstraintViolationException.class,
    HandlerMethodValidationException.class,
    HttpMessageNotReadableException.class
  })
  public ResponseEntity<Map<String, String>> constraintOrPayloadError(Exception e) {
    return status(HttpStatus.BAD_REQUEST, e.getMessage());
  }

  @ExceptionHandler(InsufficientFundsException.class)
  public ResponseEntity<Map<String, String>> unprocessable(InsufficientFundsException e) {
    return status(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
  }

  @ExceptionHandler(MaxUploadSizeExceededException.class)
  public ResponseEntity<Map<String, String>> payloadTooLarge(MaxUploadSizeExceededException e) {
    return status(HttpStatus.PAYLOAD_TOO_LARGE, "Uploaded file exceeds maximum allowed size");
  }

  private ResponseEntity<Map<String, String>> status(HttpStatus code, String message) {
    return ResponseEntity.status(code).body(Map.of("error", message));
  }
}
