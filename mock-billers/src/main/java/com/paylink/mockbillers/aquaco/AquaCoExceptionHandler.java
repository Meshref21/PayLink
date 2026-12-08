package com.paylink.mockbillers.aquaco;

import com.paylink.mockbillers.aquaco.dto.AquaCoErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = AquaCoController.class)
public class AquaCoExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(AquaCoExceptionHandler.class);

    @ExceptionHandler(AquaCoException.class)
    public ResponseEntity<AquaCoErrorResponse> handleAquaCoException(AquaCoException exception) {
        return xmlError(exception.status(), exception.errorCode(), exception.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<AquaCoErrorResponse> handleInvalidXml(
            HttpMessageNotReadableException exception) {
        return xmlError(
                HttpStatus.BAD_REQUEST,
                "AQUACO_INVALID_REQUEST",
                "Request XML is invalid");
    }

    @ExceptionHandler(InterruptedException.class)
    public ResponseEntity<AquaCoErrorResponse> handleInterrupted(InterruptedException exception) {
        Thread.currentThread().interrupt();
        return xmlError(
                HttpStatus.SERVICE_UNAVAILABLE,
                "AQUACO_UNAVAILABLE",
                "AquaCo could not complete the request");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<AquaCoErrorResponse> handleUnexpected(Exception exception) {
        LOGGER.error("Unexpected AquaCo mock-biller error", exception);
        return xmlError(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "AQUACO_INTERNAL_ERROR",
                "AquaCo could not complete the request");
    }

    private static ResponseEntity<AquaCoErrorResponse> xmlError(
            HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_XML)
                .body(new AquaCoErrorResponse(code, message));
    }

    public static class AquaCoException extends RuntimeException {
        private final String errorCode;
        private final HttpStatus status;

        public AquaCoException(String errorCode, String message, int statusCode) {
            super(message);
            this.errorCode = errorCode;
            this.status = HttpStatus.valueOf(statusCode);
        }

        public String errorCode() {
            return errorCode;
        }

        public HttpStatus status() {
            return status;
        }
    }
}
