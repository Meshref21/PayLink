package com.paylink.mockbillers.electroco;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.paylink.mockbillers.electroco.dto.BillInquiryResponse;
import com.paylink.mockbillers.electroco.dto.PaymentResponse;
import org.springframework.stereotype.Component;

@Component
public class ElectroCoBillStore {
    private final Map<String, BillInquiryResponse> bills = new ConcurrentHashMap<>();
    private final Map<String, PaymentResponse> payments = new ConcurrentHashMap<>();

    public ElectroCoBillStore() {
        bills.put("EL-1001", new BillInquiryResponse("EL-1001", "Ahmed Hassan",
                new BigDecimal("250.50"), "EGP", "UNPAID"));
        bills.put("EL-1002", new BillInquiryResponse("EL-1002", "Mona Adel",
                new BigDecimal("120.00"), "EGP", "UNPAID"));
        bills.put("EL-1003", new BillInquiryResponse("EL-1003", "Karim Said",
                new BigDecimal("540.75"), "EGP", "UNPAID"));
        bills.put("EL-1004", new BillInquiryResponse("EL-1004", "Rahma Yasser",
                new BigDecimal("250.50"), "EGP", "UNPAID"));
        bills.put("EL-1005", new BillInquiryResponse("EL-1005", "Eman Hosny",
                new BigDecimal("120.00"), "EGP", "UNPAID"));
        bills.put("EL-1006", new BillInquiryResponse("EL-1006", "Dima Adel",
                new BigDecimal("300.00"), "EGP", "UNPAID"));
        bills.put("EL-1007", new BillInquiryResponse("EL-1007", "Mohamed Meshref",
                new BigDecimal("540.75"), "EGP", "UNPAID"));
    }

    public BillInquiryResponse findBill(String meterNumber) {
        return bills.get(meterNumber);
    }

    public PaymentResponse findPayment(String referenceId) {
    return payments.get(referenceId);
}

    public PaymentResponse pay(String meterNumber, String referenceId, BigDecimal amount) {
        PaymentResponse cached = payments.get(referenceId);
        if (cached != null) {
            return cached;
        }

        BillInquiryResponse bill = bills.get(meterNumber);
        if (bill == null) {
            throw new ElectroCoExceptionHandler.MeterNotFoundException(meterNumber);
        }
        if (amount == null || bill.amountDue().compareTo(amount) != 0) {
            throw new ElectroCoExceptionHandler.PaymentRejectedException(
                    "BILLER_AMOUNT_MISMATCH", "Payment amount does not match amountDue");
        }

        PaymentResponse response = new PaymentResponse(
                "EC-" + UUID.randomUUID(), referenceId, "CONFIRMED");
        PaymentResponse existing = payments.putIfAbsent(referenceId, response);
        if (existing != null) {
            return existing;
        }

        bills.put(meterNumber, new BillInquiryResponse(
                bill.meterNumber(), bill.customerName(), new BigDecimal("0.00"),
                bill.currency(), "PAID"));
        return response;
    }

    public synchronized void reset() {
        payments.clear();
        bills.clear();
        bills.put("EL-1001", new BillInquiryResponse("EL-1001", "Ahmed Hassan",
                new BigDecimal("250.50"), "EGP", "UNPAID"));
        bills.put("EL-1002", new BillInquiryResponse("EL-1002", "Mona Adel",
                new BigDecimal("120.00"), "EGP", "UNPAID"));
        bills.put("EL-1003", new BillInquiryResponse("EL-1003", "Karim Said",
                new BigDecimal("540.75"), "EGP", "UNPAID"));
        bills.put("EL-1004", new BillInquiryResponse("EL-1004", "Rahma Yasser",
                new BigDecimal("250.50"), "EGP", "UNPAID"));
        bills.put("EL-1005", new BillInquiryResponse("EL-1005", "Eman Hosny",
                new BigDecimal("120.00"), "EGP", "UNPAID"));
        bills.put("EL-1006", new BillInquiryResponse("EL-1006", "Dima Adel",
                new BigDecimal("540.75"), "EGP", "UNPAID"));
        bills.put("EL-1007", new BillInquiryResponse("EL-1007", "Mohamed Meshref",
                new BigDecimal("300.00"), "EGP", "UNPAID"));
    }
}
