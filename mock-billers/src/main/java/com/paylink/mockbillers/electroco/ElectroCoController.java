package com.paylink.mockbillers.electroco;

import com.paylink.mockbillers.electroco.dto.PaymentRequest;
import com.paylink.mockbillers.electroco.dto.PaymentResponse;
import com.paylink.mockbillers.fault.FaultInjector;
import com.paylink.mockbillers.fault.FaultMode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/electroco")
public class ElectroCoController {
    private final ElectroCoBillStore store;
    private final FaultInjector faultInjector;

    public ElectroCoController(ElectroCoBillStore store, FaultInjector faultInjector) {
        this.store = store;
        this.faultInjector = faultInjector;
    }

    @GetMapping("/bills/{meterNumber}")
    public Object getBill(@PathVariable String meterNumber) throws InterruptedException {
        FaultMode mode = faultInjector.getMode("electroco");
        if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
            faultInjector.apply("electroco");
        }

        var bill = store.findBill(meterNumber);
        if (bill == null) {
            throw new ElectroCoExceptionHandler.MeterNotFoundException(meterNumber);
        }
        return bill;
    }

    @PostMapping("/payments")
    public ResponseEntity<?> pay(@RequestBody PaymentRequest request)
            throws InterruptedException {
        FaultMode mode = faultInjector.getMode("electroco");
        if (mode == FaultMode.REFUSE) {
            throw new ElectroCoExceptionHandler.PaymentRejectedException(
                    "BILLER_REFUSED", "Payment refused by ElectroCo");
        }
        if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
            faultInjector.apply("electroco");
        }

        return ResponseEntity.ok(store.pay(
                request.meterNumber(), request.referenceId(), request.amount()));
    }

    @GetMapping("/payments/{referenceId}")
    public ResponseEntity<PaymentResponse> getPaymentStatus(@PathVariable String referenceId)
            throws InterruptedException {
        FaultMode mode = faultInjector.getMode("electroco");
        if (mode == FaultMode.REFUSE) {
            throw new ElectroCoExceptionHandler.PaymentRejectedException(
                    "BILLER_REFUSED", "Payment refused by ElectroCo");
        }
        if (mode == FaultMode.SLOW || mode == FaultMode.TIMEOUT) {
            faultInjector.apply("electroco");
        }

        PaymentResponse payment = store.findPayment(referenceId);
        if (payment == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(payment);
    }
}
