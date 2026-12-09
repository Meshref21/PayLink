package com.paylink.biller.topupnet;

import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.biller.topupnet.dto.TopUpNetInquiryRequest;
import com.paylink.biller.topupnet.dto.TopUpNetInquiryResponse;
import com.paylink.biller.topupnet.dto.TopUpNetTopUpRequest;
import com.paylink.biller.topupnet.dto.TopUpNetTopUpResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Asynchronous REST JSON adapter for the TopUpNet mobile top-up biller ({@code TOPUP_NET}). */
@Component("TOPUP_NET")
public class TopUpNetAdapter implements BillerAdapter {

  private final RestClient restClient;
  private final String callbackUrl;

  /** Creates a TopUpNet adapter wired to the configured REST client and callback URL. */
  @Autowired
  public TopUpNetAdapter(
      @Qualifier("topUpNetRestClient") RestClient restClient,
      @Value("${paylink.billers.topupnet.callback-url:http://app:8080/api/callbacks/topupnet}")
          String callbackUrl) {
    this.restClient = restClient;
    this.callbackUrl = callbackUrl;
  }

  @Override
  public BillerResponse inquire(BillerRequest request) {
    String phoneNumber = extractPhoneNumber(request);
    try {
      TopUpNetInquiryResponse result =
          restClient
              .post()
              .uri("/api/topupnet/inquiry")
              .contentType(MediaType.APPLICATION_JSON)
              .accept(MediaType.APPLICATION_JSON)
              .body(new TopUpNetInquiryRequest(phoneNumber))
              .retrieve()
              .body(TopUpNetInquiryResponse.class);

      if (result == null || !result.eligible()) {
        return unavailable(request, "Subscriber is not eligible for mobile top-up");
      }
      return new BillerResponse(
          request.reference(),
          null,
          "ELIGIBLE",
          "Subscriber is eligible for mobile top-up",
          false,
          null);
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == 404) {
        return new BillerResponse(
            request.reference(), null, "NOT_FOUND", "Subscriber phone number not found", false);
      }
      if (exception.getStatusCode().value() == 422) {
        return new BillerResponse(
            request.reference(), null, "REFUSED", "Subscriber inquiry was refused", false);
      }
      if (exception.getStatusCode().is5xxServerError()) {
        return unavailable(request, "Biller is unavailable");
      }
      return unavailable(request, "Biller inquiry failed");
    } catch (ResourceAccessException exception) {
      return timedOut(request);
    } catch (RestClientException exception) {
      return unavailable(request, "Biller returned an invalid inquiry response");
    }
  }

  @Override
  public BillerResponse pay(BillerRequest request) {
    String phoneNumber = extractPhoneNumber(request);
    TopUpNetTopUpRequest payload =
        new TopUpNetTopUpRequest(
            request.reference(),
            phoneNumber,
            request.amount().amount(),
            request.amount().currency(),
            callbackUrl);
    try {
      TopUpNetTopUpResponse result =
          restClient
              .post()
              .uri("/api/topupnet/topup")
              .contentType(MediaType.APPLICATION_JSON)
              .accept(MediaType.APPLICATION_JSON)
              .body(payload)
              .retrieve()
              .body(TopUpNetTopUpResponse.class);

      if (result == null || result.status() == null || result.status().isBlank()) {
        return unavailable(request, "Biller returned an invalid payment response");
      }
      if ("ACCEPTED".equalsIgnoreCase(result.status())) {
        return new BillerResponse(
            request.reference(),
            result.transactionId(),
            "ACCEPTED",
            "Top-up request accepted for asynchronous processing",
            false);
      }
      if ("SUCCESS".equalsIgnoreCase(result.status())
          || "CONFIRMED".equalsIgnoreCase(result.status())) {
        return new BillerResponse(
            request.reference(), result.transactionId(), "CONFIRMED", "Top-up completed", false);
      }
      if ("FAILED".equalsIgnoreCase(result.status())
          || "REFUSED".equalsIgnoreCase(result.status())) {
        return new BillerResponse(
            request.reference(), result.transactionId(), "REFUSED", "Top-up was refused", false);
      }
      return unavailable(request, "Biller returned an unsupported payment status");
    } catch (RestClientResponseException exception) {
      if (exception.getStatusCode().value() == 404) {
        return new BillerResponse(
            request.reference(), null, "NOT_FOUND", "Subscriber phone number not found", false);
      }
      if (exception.getStatusCode().value() == 422) {
        return new BillerResponse(
            request.reference(), null, "REFUSED", "Top-up was refused by biller", false);
      }
      if (exception.getStatusCode().is5xxServerError()) {
        return unavailable(request, "Biller is unavailable");
      }
      return unavailable(request, "Biller payment failed");
    } catch (ResourceAccessException exception) {
      return timedOut(request);
    } catch (RestClientException exception) {
      return unavailable(request, "Biller returned an invalid payment response");
    }
  }

  @Override
  public BillerResponse queryStatus(String reference) {
    return new BillerResponse(
        reference,
        null,
        "UNAVAILABLE",
        "Status queries are not supported; results arrive asynchronously via callback",
        false);
  }

  private static String extractPhoneNumber(BillerRequest request) {
    String phone = request.inputFields().get("phone_number");
    if (phone == null || phone.isBlank()) {
      phone = request.inputFields().get("phoneNumber");
    }
    return phone;
  }

  private static BillerResponse unavailable(BillerRequest request, String message) {
    return new BillerResponse(request.reference(), null, "UNAVAILABLE", message, false);
  }

  private static BillerResponse timedOut(BillerRequest request) {
    return new BillerResponse(
        request.reference(), null, "TIMED_OUT", "Biller request timed out", true);
  }
}
