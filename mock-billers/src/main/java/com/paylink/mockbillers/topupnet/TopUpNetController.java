package com.paylink.mockbillers.topupnet;

import com.paylink.mockbillers.fault.FaultInjector;
import com.paylink.mockbillers.fault.FaultMode;
import com.paylink.mockbillers.topupnet.TopUpNetExceptionHandler.TopUpNetException;
import com.paylink.mockbillers.topupnet.dto.TopUpNetCallbackPayload;
import com.paylink.mockbillers.topupnet.dto.TopUpNetInquiryRequest;
import com.paylink.mockbillers.topupnet.dto.TopUpNetInquiryResponse;
import com.paylink.mockbillers.topupnet.dto.TopUpNetTopUpRequest;
import com.paylink.mockbillers.topupnet.dto.TopUpNetTopUpResponse;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mock asynchronous TopUpNet mobile top-up provider hosted inside {@code mock-billers}.
 *
 * <p>Deterministic phone-number triggers (all valid {@code ^01[0125][0-9]{8}$}):
 * <ul>
 *   <li>Ending in {@code 9999}: sleeps longer than 10s before returning 202 (timeout -> Unknown)</li>
 *   <li>Ending in {@code 8888}: sleeps longer than 10s before returning 202, then sends late SUCCESS callback</li>
 *   <li>Ending in {@code 0000}: returns 202 immediately, then sends {@code FAILED} callback</li>
 *   <li>Ending in {@code 6666}: returns 202 immediately, then sends duplicate {@code SUCCESS} callbacks</li>
 *   <li>{@code 01099999999}: returns 404 subscriber not found on inquiry</li>
 *   <li>Any other valid number: returns 202 immediately, then sends one {@code SUCCESS} callback</li>
 * </ul>
 */
@RestController
@RequestMapping(path = "/api/topupnet", produces = MediaType.APPLICATION_JSON_VALUE)
public class TopUpNetController {

  private static final Pattern EGYPT_MOBILE_PATTERN = Pattern.compile("^01[0125][0-9]{8}$");

  private final TopUpNetCallbackDispatcher dispatcher;
  private final FaultInjector faultInjector;
  private final long callbackDelayMs;
  private final long timeoutDelayMs;

  public TopUpNetController(
      TopUpNetCallbackDispatcher dispatcher,
      FaultInjector faultInjector,
      @Value("${paylink.mock.topupnet.callback-delay-ms:500}") long callbackDelayMs,
      @Value("${paylink.mock.topupnet.timeout-delay-ms:12000}") long timeoutDelayMs) {
    this.dispatcher = dispatcher;
    this.faultInjector = faultInjector;
    this.callbackDelayMs = callbackDelayMs;
    this.timeoutDelayMs = timeoutDelayMs;
  }

  @PostMapping(path = "/inquiry", consumes = MediaType.APPLICATION_JSON_VALUE)
  public TopUpNetInquiryResponse inquire(@RequestBody TopUpNetInquiryRequest request)
      throws InterruptedException {
    FaultMode mode = faultInjector.getMode("topupnet");
    if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
      faultInjector.apply("topupnet");
    }

    String phone = requireValidPhone(request != null ? request.phoneNumber() : null);
    if ("01099999999".equals(phone)) {
      throw new TopUpNetException(
          "TOPUPNET_SUBSCRIBER_NOT_FOUND", "Subscriber phone number not found", 404);
    }
    return new TopUpNetInquiryResponse(
        phone, "TopUpNet", true, "ELIGIBLE", "Subscriber is eligible for mobile top-up");
  }

  @PostMapping(path = "/topup", consumes = MediaType.APPLICATION_JSON_VALUE)
  public ResponseEntity<TopUpNetTopUpResponse> topUp(@RequestBody TopUpNetTopUpRequest request)
      throws InterruptedException {
    FaultMode mode = faultInjector.getMode("topupnet");
    if (mode == FaultMode.REFUSE) {
      throw new TopUpNetException(
          "TOPUPNET_PAYMENT_REFUSED", "TopUpNet refused the top-up request", 422);
    }
    if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
      faultInjector.apply("topupnet");
    }

    if (request == null || request.referenceId() == null || request.referenceId().isBlank()) {
      throw new TopUpNetException("TOPUPNET_INVALID_REQUEST", "referenceId is required", 400);
    }
    String phone = requireValidPhone(request.phoneNumber());
    if (request.amount() == null || request.amount().signum() <= 0) {
      throw new TopUpNetException("TOPUPNET_INVALID_AMOUNT", "amount must be positive", 400);
    }
    if (request.callbackUrl() == null || request.callbackUrl().isBlank()) {
      throw new TopUpNetException("TOPUPNET_INVALID_REQUEST", "callbackUrl is required", 400);
    }

    String transactionId = "TUN-" + UUID.randomUUID();
    if (phone.endsWith("9999")) {
      Thread.sleep(timeoutDelayMs);
      return ResponseEntity.status(HttpStatus.ACCEPTED)
          .contentType(MediaType.APPLICATION_JSON)
          .body(new TopUpNetTopUpResponse(
              transactionId, request.referenceId(), "ACCEPTED", "Top-up accepted after delay"));
    }

    if (phone.endsWith("8888")) {
      Thread.sleep(timeoutDelayMs);
      dispatcher.scheduleCallback(
          request.callbackUrl(),
          new TopUpNetCallbackPayload(
              request.referenceId(), transactionId, "SUCCESS", "Top-up completed after delay"),
          callbackDelayMs,
          1);
      return ResponseEntity.status(HttpStatus.ACCEPTED)
          .contentType(MediaType.APPLICATION_JSON)
          .body(new TopUpNetTopUpResponse(
              transactionId, request.referenceId(), "ACCEPTED", "Top-up accepted after delay"));
    }

    if (phone.endsWith("0000")) {
      dispatcher.scheduleCallback(
          request.callbackUrl(),
          new TopUpNetCallbackPayload(
              request.referenceId(), transactionId, "FAILED", "Carrier rejected top-up"),
          callbackDelayMs,
          1);
    } else if (phone.endsWith("6666")) {
      dispatcher.scheduleCallback(
          request.callbackUrl(),
          new TopUpNetCallbackPayload(
              request.referenceId(), transactionId, "SUCCESS", "Top-up completed"),
          callbackDelayMs,
          2);
    } else {
      dispatcher.scheduleCallback(
          request.callbackUrl(),
          new TopUpNetCallbackPayload(
              request.referenceId(), transactionId, "SUCCESS", "Top-up completed"),
          callbackDelayMs,
          1);
    }

    return ResponseEntity.status(HttpStatus.ACCEPTED)
        .contentType(MediaType.APPLICATION_JSON)
        .body(new TopUpNetTopUpResponse(
            transactionId,
            request.referenceId(),
            "ACCEPTED",
            "Top-up request accepted for processing"));
  }

  private static String requireValidPhone(String phone) {
    if (phone == null || !EGYPT_MOBILE_PATTERN.matcher(phone.trim()).matches()) {
      throw new TopUpNetException(
          "TOPUPNET_INVALID_PHONE", "Phone number must match ^01[0125][0-9]{8}$", 400);
    }
    return phone.trim();
  }
}
