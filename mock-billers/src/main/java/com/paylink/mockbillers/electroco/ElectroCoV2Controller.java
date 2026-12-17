package com.paylink.mockbillers.electroco;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.mockbillers.electroco.dto.BillInquiryResponse;
import com.paylink.mockbillers.electroco.dto.BillInquiryV2Response;
import com.paylink.mockbillers.electroco.dto.PaymentResponse;
import com.paylink.mockbillers.electroco.dto.PaymentV2Request;
import com.paylink.mockbillers.electroco.dto.PaymentV2Response;
import com.paylink.mockbillers.fault.FaultInjector;
import com.paylink.mockbillers.fault.FaultMode;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ElectroCo v2 mock: new field names, piasters and mandatory HMAC signatures. */
@RestController
@RequestMapping("/api/electroco/v2")
public class ElectroCoV2Controller {
    private final ElectroCoBillStore store;
    private final ElectroCoSignatureVerifier verifier;
    private final FaultInjector faultInjector;
    private final ObjectMapper objectMapper;

    public ElectroCoV2Controller(
            ElectroCoBillStore store,
            ElectroCoSignatureVerifier verifier,
            FaultInjector faultInjector,
            ObjectMapper objectMapper) {
        this.store = store;
        this.verifier = verifier;
        this.faultInjector = faultInjector;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/bills/{meterId}")
    public Object getBill(
            @PathVariable String meterId,
            @RequestHeader(value = ElectroCoRequestSigner.TIMESTAMP_HEADER, required = false)
                    String timestamp,
            @RequestHeader(value = ElectroCoRequestSigner.SIGNATURE_HEADER, required = false)
                    String signature,
            HttpServletRequest httpRequest) throws InterruptedException {
        verifier.verify("GET", httpRequest.getRequestURI(), timestamp, signature, "");
        applyDelay();
        BillInquiryResponse bill = store.findBill(meterId);
        if (bill == null) {
            throw new ElectroCoExceptionHandler.MeterNotFoundException(meterId);
        }
        return new BillInquiryV2Response(
                bill.meterNumber(),
                bill.customerName(),
                bill.amountDue().movePointRight(2).longValueExact(),
                bill.currency(),
                bill.status());
    }

    @GetMapping("/payments/{paymentReference}")
    public Object getPayment(
            @PathVariable String paymentReference,
            @RequestHeader(value = ElectroCoRequestSigner.TIMESTAMP_HEADER, required = false)
                    String timestamp,
            @RequestHeader(value = ElectroCoRequestSigner.SIGNATURE_HEADER, required = false)
                    String signature,
            HttpServletRequest httpRequest) throws InterruptedException {
        verifier.verify("GET", httpRequest.getRequestURI(), timestamp, signature, "");
        applyDelay();
        PaymentResponse payment = store.findPayment(paymentReference);
        if (payment == null) {
            throw new ElectroCoExceptionHandler.MeterNotFoundException(paymentReference);
        }
        return toV2(payment);
    }

    @PostMapping("/payments")
    public ResponseEntity<?> pay(
            @RequestBody String rawBody,
            @RequestHeader(value = ElectroCoRequestSigner.TIMESTAMP_HEADER, required = false)
                    String timestamp,
            @RequestHeader(value = ElectroCoRequestSigner.SIGNATURE_HEADER, required = false)
                    String signature,
            HttpServletRequest httpRequest) throws InterruptedException {
        verifier.verify("POST", httpRequest.getRequestURI(), timestamp, signature, rawBody);
        PaymentV2Request request;
        try {
            request = objectMapper.readValue(rawBody, PaymentV2Request.class);
        } catch (JsonProcessingException exception) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "INVALID_PAYLOAD",
                    "message", "Malformed ElectroCo payment payload"));
        }
        FaultMode mode = faultInjector.getMode("electroco");
        if (mode == FaultMode.REFUSE) {
            throw new ElectroCoExceptionHandler.PaymentRejectedException(
                    "BILLER_REFUSED", "Payment refused by ElectroCo");
        }
        applyDelay();
        PaymentResponse payment = store.pay(
                request.meterId(),
                request.paymentReference(),
                BigDecimal.valueOf(request.amountPiasters(), 2));
        return ResponseEntity.ok(toV2(payment));
    }

    private void applyDelay() throws InterruptedException {
        FaultMode mode = faultInjector.getMode("electroco");
        if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
            faultInjector.apply("electroco");
        }
    }

    private static PaymentV2Response toV2(PaymentResponse payment) {
        return new PaymentV2Response(
                payment.transactionId(),
                payment.referenceId(),
                payment.status());
    }
}
