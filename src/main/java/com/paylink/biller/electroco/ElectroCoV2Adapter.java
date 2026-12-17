package com.paylink.biller.electroco;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.biller.electroco.dto.ElectroCoV2BillResponse;
import com.paylink.biller.electroco.dto.ElectroCoV2PaymentRequest;
import com.paylink.biller.electroco.dto.ElectroCoV2PaymentResponse;
import com.paylink.shared.money.Money;
import java.time.Instant;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * ElectroCo v2 adapter: new field names, amounts in piasters and signed requests.
 *
 * <p>Activated by {@code paylink.billers.electroco.api-version=v2}. Conversion between EGP and
 * piasters happens only here, so the rest of the system keeps using {@link Money} in EGP.
 */
@Component("ELECTROCO")
@ConditionalOnProperty(name = "paylink.billers.electroco.api-version", havingValue = "v2")
public class ElectroCoV2Adapter implements BillerAdapter {

    private static final String BILLS_PATH = "/api/electroco/v2/bills/";
    private static final String PAYMENTS_PATH = "/api/electroco/v2/payments";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String secret;

    public ElectroCoV2Adapter(
            @Qualifier("electroCoRestClient") RestClient restClient,
            ObjectMapper objectMapper,
            @Value("${paylink.billers.electroco.hmac-secret}") String secret) {
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.secret = secret;
    }

    @Override
    public BillerResponse inquire(BillerRequest request) {
        String meterId = request.inputFields().get("meterNumber");
        try {
            ElectroCoV2BillResponse bill =
                    signedGet(BILLS_PATH + meterId, ElectroCoV2BillResponse.class);
            if (bill == null) {
                return unavailable(request, "ElectroCo returned an empty inquiry response");
            }
            Money amountDue = Money.ofMinor(bill.amountPiasters(), bill.currencyCode());
            return new BillerResponse(
                    request.reference(),
                    null,
                    bill.billStatus(),
                    "ElectroCo bill found; amount due "
                            + amountDue.amount().toPlainString() + " " + amountDue.currency(),
                    false,
                    amountDue);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return new BillerResponse(
                        request.reference(), null, "METER_NOT_FOUND",
                        "meter not found at ElectroCo: " + meterId, false);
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
        String meterId = request.inputFields().get("meterNumber");
        ElectroCoV2PaymentRequest payment = new ElectroCoV2PaymentRequest(
                meterId, request.reference(), request.amount().toMinorUnits());
        try {
            ElectroCoV2PaymentResponse result =
                    signedPost(PAYMENTS_PATH, payment, ElectroCoV2PaymentResponse.class);
            if (result == null) {
                return unavailable(request, "ElectroCo returned an empty payment response");
            }
            return new BillerResponse(
                    request.reference(),
                    result.billerTransactionId(),
                    result.paymentStatus(),
                    "ElectroCo payment "
                            + result.paymentStatus().toLowerCase(Locale.ROOT),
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
                        "meter not found at ElectroCo: " + meterId, false);
            }
            return unavailable(request, "ElectroCo payment failed: "
                    + exception.getStatusText());
        } catch (ResourceAccessException exception) {
            return timedOut(request);
        }
    }

    @Override
    public BillerResponse queryStatus(String reference) {
        try {
            ElectroCoV2PaymentResponse result = signedGet(
                    PAYMENTS_PATH + "/" + reference, ElectroCoV2PaymentResponse.class);
            if (result == null) {
                return new BillerResponse(reference, null, "UNAVAILABLE",
                        "ElectroCo returned an empty status response", false);
            }
            return new BillerResponse(
                    reference,
                    result.billerTransactionId(),
                    result.paymentStatus(),
                    "ElectroCo payment "
                            + result.paymentStatus().toLowerCase(Locale.ROOT),
                    false);
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                // no record (yet): NOT a refusal, the payment may still be in flight
                return new BillerResponse(reference, null, "NOT_FOUND",
                        "ElectroCo has no record of " + reference, false);
            }
            return new BillerResponse(reference, null, "UNAVAILABLE",
                    "ElectroCo status query failed: " + exception.getStatusText(), false);
        } catch (ResourceAccessException exception) {
            return new BillerResponse(reference, null, "TIMED_OUT",
                    "ElectroCo request timed out", true);
        }
    }

    private <T> T signedGet(String path, Class<T> responseType) {
        long timestamp = Instant.now().getEpochSecond();
        String signature =
                ElectroCoRequestSigner.sign("GET", path, timestamp, "", secret);
        return restClient.get()
                .uri(path)
                .header(ElectroCoRequestSigner.TIMESTAMP_HEADER, Long.toString(timestamp))
                .header(ElectroCoRequestSigner.SIGNATURE_HEADER, signature)
                .retrieve()
                .body(responseType);
    }

    private <T> T signedPost(String path, Object body, Class<T> responseType) {
        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize ElectroCo payment request", exception);
        }
        long timestamp = Instant.now().getEpochSecond();
        String signature =
                ElectroCoRequestSigner.sign("POST", path, timestamp, json, secret);
        return restClient.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .header(ElectroCoRequestSigner.TIMESTAMP_HEADER, Long.toString(timestamp))
                .header(ElectroCoRequestSigner.SIGNATURE_HEADER, signature)
                .body(json)
                .retrieve()
                .body(responseType);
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
