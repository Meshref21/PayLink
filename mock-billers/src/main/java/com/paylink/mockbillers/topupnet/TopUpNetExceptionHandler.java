package com.paylink.mockbillers.topupnet;

import com.paylink.mockbillers.topupnet.dto.TopUpNetErrorResponse;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = TopUpNetController.class)
public class TopUpNetExceptionHandler {

  @ExceptionHandler(TopUpNetException.class)
  public ResponseEntity<TopUpNetErrorResponse> handleTopUpNetException(TopUpNetException ex) {
    return ResponseEntity.status(ex.getStatus())
        .contentType(MediaType.APPLICATION_JSON)
        .body(new TopUpNetErrorResponse(ex.getErrorCode(), ex.getMessage()));
  }

  public static class TopUpNetException extends RuntimeException {
    private final String errorCode;
    private final int status;

    public TopUpNetException(String errorCode, String message, int status) {
      super(message);
      this.errorCode = errorCode;
      this.status = status;
    }

    public String getErrorCode() {
      return errorCode;
    }

    public int getStatus() {
      return status;
    }
  }
}
