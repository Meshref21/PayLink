package com.paylink.mockbillers.aquaco;

import com.paylink.mockbillers.aquaco.dto.AquaCoInquiryRequest;
import com.paylink.mockbillers.aquaco.dto.AquaCoInquiryResponse;
import com.paylink.mockbillers.aquaco.dto.AquaCoPaymentRequest;
import com.paylink.mockbillers.aquaco.dto.AquaCoPaymentResponse;
import com.paylink.mockbillers.fault.FaultInjector;
import com.paylink.mockbillers.fault.FaultMode;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/aquaco", produces = MediaType.APPLICATION_XML_VALUE)
public class AquaCoController {
    private final AquaCoBillStore store;
    private final FaultInjector faultInjector;
    private final long delayMinMs;
    private final long delayMaxMs;

    public AquaCoController(
            AquaCoBillStore store,
            FaultInjector faultInjector,
            @Value("${paylink.mock.aquaco.delay-min-ms:2000}") long delayMinMs,
            @Value("${paylink.mock.aquaco.delay-max-ms:4000}") long delayMaxMs) {
        if (delayMinMs < 0 || delayMaxMs < delayMinMs) {
            throw new IllegalArgumentException(
                    "AquaCo delay bounds must be non-negative and max must be >= min");
        }
        this.store = store;
        this.faultInjector = faultInjector;
        this.delayMinMs = delayMinMs;
        this.delayMaxMs = delayMaxMs;
    }

    @PostMapping(path = "/inquiry", consumes = MediaType.APPLICATION_XML_VALUE)
    public AquaCoInquiryResponse inquire(@RequestBody AquaCoInquiryRequest request)
            throws InterruptedException {
        beforeResponse();
        return store.findBill(request.accountNumber());
    }

    @PostMapping(path = "/pay", consumes = MediaType.APPLICATION_XML_VALUE)
    public AquaCoPaymentResponse pay(@RequestBody AquaCoPaymentRequest request)
            throws InterruptedException {
        beforeResponse();
        return store.pay(request.accountNumber(), request.amount());
    }

    private void beforeResponse() throws InterruptedException {
        long delay = delayMinMs == delayMaxMs
                ? delayMinMs
                : ThreadLocalRandom.current().nextLong(delayMinMs, delayMaxMs + 1);
        if (delay > 0) {
            Thread.sleep(delay);
        }

        FaultMode mode = faultInjector.getMode("aquaco");
        if (mode == FaultMode.REFUSE) {
            throw new AquaCoExceptionHandler.AquaCoException(
                    "AQUACO_PAYMENT_REFUSED",
                    "AquaCo refused the request",
                    422);
        }
        if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
            faultInjector.apply("aquaco");
        }
    }
}
