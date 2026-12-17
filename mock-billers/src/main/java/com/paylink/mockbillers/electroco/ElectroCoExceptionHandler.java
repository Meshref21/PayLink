package com.paylink.mockbillers.electroco;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ElectroCoExceptionHandler {
    @ExceptionHandler(MeterNotFoundException.class)
    public ResponseEntity<Void> handleMeterNotFound(MeterNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
    }

    @ExceptionHandler(PaymentRejectedException.class)
    public ResponseEntity<Map<String, String>> handlePaymentRejected(PaymentRejectedException exception) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(Map.of(
                        "error", exception.error(),
                        "message", exception.message()));
    }

    @ExceptionHandler(InvalidSignatureException.class)
    public ResponseEntity<Map<String, String>> handleInvalidSignature(InvalidSignatureException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of(
                        "error", "INVALID_SIGNATURE",
                        "message", exception.getMessage()));
    }

    public static class MeterNotFoundException extends RuntimeException {
        public MeterNotFoundException(String meterNumber) {
            super("Unknown meter: " + meterNumber);
        }
    }

    public static class PaymentRejectedException extends RuntimeException {
        private final String error;
        private final String message;

        public PaymentRejectedException(String error, String message) {
            super(message);
            this.error = error;
            this.message = message;
        }

        public String error() {
            return error;
        }

        public String message() {
            return message;
        }
    }

    public static class InvalidSignatureException extends RuntimeException {
        public InvalidSignatureException(String message) {
            super(message);
        }
    }
}
