package com.paylink.biller.aquaco;

import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.biller.aquaco.dto.AquaCoInquiryRequest;
import com.paylink.biller.aquaco.dto.AquaCoInquiryResponse;
import com.paylink.biller.aquaco.dto.AquaCoPaymentRequest;
import com.paylink.biller.aquaco.dto.AquaCoPaymentResponse;
import com.paylink.shared.money.Money;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component("AQUACO")
public class AquaCoAdapter implements BillerAdapter {
    private final RestClient restClient;

    public AquaCoAdapter(@Qualifier("aquaCoRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public BillerResponse inquire(BillerRequest request) {
        try {
            AquaCoInquiryResponse result = restClient.post()
                    .uri("/aquaco/inquiry")
                    .contentType(MediaType.APPLICATION_XML)
                    .accept(MediaType.APPLICATION_XML)
                    .body(new AquaCoInquiryRequest(
                            request.inputFields().get("accountNumber")))
                    .retrieve()
                    .body(AquaCoInquiryResponse.class);

            if (result == null || result.amountDue() == null
                    || result.amountDue().signum() < 0
                    || result.currency() == null || result.currency().isBlank()) {
                return unavailable(request, "Biller returned an invalid inquiry response");
            }
            String status = result.amountDue().signum() == 0 ? "PAID" : "UNPAID";
            Money amountDue;
            try {
                amountDue = Money.of(result.amountDue(), result.currency());
            } catch (IllegalArgumentException exception) {
                return unavailable(request, "Biller returned an invalid inquiry response");
            }
            return new BillerResponse(
                    request.reference(),
                    null,
                    status,
                    "Bill inquiry completed",
                    false,
                    amountDue);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return new BillerResponse(
                        request.reference(), null, "NOT_FOUND",
                        "Account was not found", false);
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
        try {
            AquaCoPaymentResponse result = restClient.post()
                    .uri("/aquaco/pay")
                    .contentType(MediaType.APPLICATION_XML)
                    .accept(MediaType.APPLICATION_XML)
                    .body(new AquaCoPaymentRequest(
                            request.inputFields().get("accountNumber"),
                            request.amount().amount()))
                    .retrieve()
                    .body(AquaCoPaymentResponse.class);

            if (result == null || result.transactionId() == null
                    || result.transactionId().isBlank()
                    || result.status() == null) {
                return unavailable(request, "Biller returned an invalid payment response");
            }
            if (!"SUCCESS".equalsIgnoreCase(result.status())) {
                return new BillerResponse(
                        request.reference(), result.transactionId(), "REFUSED",
                        "Payment was refused", false);
            }
            return new BillerResponse(
                    request.reference(),
                    result.transactionId(),
                    "CONFIRMED",
                    "Payment completed",
                    false);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return new BillerResponse(
                        request.reference(), null, "NOT_FOUND",
                        "Account was not found", false);
            }
            if (exception.getStatusCode().value() == 422) {
                return new BillerResponse(
                        request.reference(), null, "REFUSED",
                        "Payment was refused", false);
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
                reference, null, "UNAVAILABLE",
                "Payment status queries are not supported", false);
    }

    private static BillerResponse unavailable(BillerRequest request, String message) {
        return new BillerResponse(request.reference(), null, "UNAVAILABLE", message, false);
    }

    private static BillerResponse timedOut(BillerRequest request) {
        return new BillerResponse(
                request.reference(), null, "TIMED_OUT",
                "Biller request timed out", true);
    }
}
