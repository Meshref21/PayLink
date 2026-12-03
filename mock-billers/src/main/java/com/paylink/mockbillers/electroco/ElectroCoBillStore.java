package com.paylink.mockbillers.electroco;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.paylink.mockbillers.electroco.dto.BillInquiryResponse;
import com.paylink.mockbillers.electroco.dto.PaymentResponse;
import org.springframework.stereotype.Component;

@Component
public class ElectroCoBillStore {
    private final Map<String, BillInquiryResponse> bills = new ConcurrentHashMap<>();
    private final Map<String, PaymentResponse> payments = new ConcurrentHashMap<>();

    public BillInquiryResponse findBill(String meterNumber) {
        return null;
    }

    public PaymentResponse pay(String meterNumber, String referenceId) {
        return null;
    }
}
