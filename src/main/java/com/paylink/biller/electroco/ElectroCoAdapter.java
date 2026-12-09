package com.paylink.biller.electroco;

import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.biller.electroco.dto.ElectroCoBillInquiryResponse;
import com.paylink.biller.electroco.dto.ElectroCoPaymentRequest;
import com.paylink.biller.electroco.dto.ElectroCoPaymentResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.shared.money.Money;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component("ELECTROCO")
public class ElectroCoAdapter implements BillerAdapter {
    private final RestClient restClient;

    public ElectroCoAdapter(@Qualifier("electroCoRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public BillerResponse inquire(BillerRequest request) {
        String meterNumber = request.inputFields().get("meterNumber");
        try {
            ElectroCoBillInquiryResponse bill = restClient.get()
                    .uri("/api/electroco/bills/{meterNumber}", meterNumber)
                    .retrieve()
                    .body(ElectroCoBillInquiryResponse.class);

            if (bill == null) {
                return unavailable(request, "ElectroCo returned an empty inquiry response");
            }
            return new BillerResponse(
                    request.reference(),
                    null,
                    bill.status(),
                    "ElectroCo bill found; amount due "
                            + bill.amountDue().toPlainString() + " " + bill.currency(),
                    false,
                    Money.of(bill.amountDue(), bill.currency()));
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return new BillerResponse(
                        request.reference(), null, "METER_NOT_FOUND",
                        "meter not found at ElectroCo: " + meterNumber, false);
            }
            if (exception.getStatusCode().is5xxServerError()) {
                return unavailable(request, "ElectroCo is unavailable");
            }
            return unavailable(request, "ElectroCo inquiry failed: "
                    + exception.getStatusText());
        } catch (ResourceAccessException exception) {
            return timedOut(request);
        }
    }

    @Override
    public BillerResponse pay(BillerRequest request) {
        String meterNumber = request.inputFields().get("meterNumber");
        ElectroCoPaymentRequest payment = new ElectroCoPaymentRequest(
                meterNumber, request.reference(), request.amount().amount());

        try {
            ElectroCoPaymentResponse result = restClient.post()
                    .uri("/api/electroco/payments")
                    .body(payment)
                    .retrieve()
                    .body(ElectroCoPaymentResponse.class);

            if (result == null) {
                return unavailable(request, "ElectroCo returned an empty payment response");
            }
            return new BillerResponse(
                    request.reference(),
                    result.transactionId(),
                    result.status(),
                    "ElectroCo payment " + result.status().toLowerCase(),
                    false);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 422) {
                return new BillerResponse(
                        request.reference(), null, "REFUSED",
                        extractMessage(exception), false);
            }
            if (exception.getStatusCode().is5xxServerError()) {
                return unavailable(request, "ElectroCo is unavailable");
            }
            if (exception.getStatusCode().value() == 404) {
                return new BillerResponse(
                        request.reference(), null, "METER_NOT_FOUND",
                        "meter not found at ElectroCo: " + meterNumber, false);
            }
            return unavailable(request, "ElectroCo payment failed: "
                    + exception.getStatusText());
        } catch (ResourceAccessException exception) {
            return timedOut(request);
        }
    }

    @Override
    public BillerResponse queryStatus(String reference) {
        if (reference == null || reference.isBlank()) {
            throw new IllegalArgumentException("reference must not be null or blank");
        }
        try {
            ElectroCoPaymentResponse result = restClient.get()
                    .uri("/api/electroco/payments/{reference}", reference)
                    .retrieve()
                    .body(ElectroCoPaymentResponse.class);

            if (result == null || result.status() == null || result.status().isBlank()) {
                return new BillerResponse(
                        reference, null, "UNAVAILABLE",
                        "ElectroCo returned an empty status response", false);
            }
            if ("CONFIRMED".equalsIgnoreCase(result.status())
                    || "SUCCESS".equalsIgnoreCase(result.status())) {
                return new BillerResponse(
                        reference, result.transactionId(), "CONFIRMED",
                        "ElectroCo payment confirmed", false);
            }
            if ("REFUSED".equalsIgnoreCase(result.status())
                    || "FAILED".equalsIgnoreCase(result.status())
                    || "DECLINED".equalsIgnoreCase(result.status())) {
                return new BillerResponse(
                        reference, result.transactionId(), "REFUSED",
                        "ElectroCo payment " + result.status().toLowerCase(Locale.ROOT), false);
            }
            return new BillerResponse(
                    reference, result.transactionId(), result.status(),
                    "ElectroCo payment " + result.status().toLowerCase(Locale.ROOT), false);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 422) {
                return new BillerResponse(
                        reference, null, "REFUSED", extractMessage(exception), false);
            }
            if (exception.getStatusCode().value() == 404) {
                return new BillerResponse(
                        reference, null, "NOT_FOUND",
                        "ElectroCo payment not found: " + reference, false);
            }
            if (exception.getStatusCode().is5xxServerError()) {
                return new BillerResponse(
                        reference, null, "UNAVAILABLE", "ElectroCo is unavailable", false);
            }
            return new BillerResponse(
                    reference, null, "UNAVAILABLE",
                    "ElectroCo status query failed: " + exception.getStatusText(), false);
        } catch (ResourceAccessException exception) {
            return new BillerResponse(
                    reference, null, "TIMED_OUT", "ElectroCo status query timed out", true);
        }
    }

    private static BillerResponse unavailable(BillerRequest request, String message) {
        return new BillerResponse(request.reference(), null, "UNAVAILABLE", message, false);
    }

    private static BillerResponse timedOut(BillerRequest request) {
        return new BillerResponse(
                request.reference(), null, "TIMED_OUT",
                "ElectroCo request timed out", true);
    }

    private static String extractMessage(RestClientResponseException exception) {
        try {
            JsonNode body = new ObjectMapper().readTree(exception.getResponseBodyAsString());
            JsonNode message = body.get("message");
            if (message != null && !message.asText().isBlank()) {
                return message.asText();
            }
        } catch (Exception ignored) {
            // Fall through to the HTTP reason phrase.
        }
        return "ElectroCo payment refused";
    }
}
