package com.paylink.mockbillers.aquaco;

import com.paylink.mockbillers.aquaco.dto.AquaCoInquiryResponse;
import com.paylink.mockbillers.aquaco.dto.AquaCoPaymentResponse;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class AquaCoBillStore {
    private final Map<String, BigDecimal> bills = new ConcurrentHashMap<>();

    public AquaCoBillStore() {
        bills.put("200001", new BigDecimal("180.00"));
        bills.put("200002", new BigDecimal("325.50"));
        bills.put("200003", new BigDecimal("95.75"));
    }

    public AquaCoInquiryResponse findBill(String accountNumber) {
        BigDecimal amountDue = bills.get(accountNumber);
        if (amountDue == null) {
            throw new AquaCoExceptionHandler.AquaCoException(
                    "AQUACO_ACCOUNT_NOT_FOUND",
                    "Account not found at AquaCo",
                    404);
        }
        return new AquaCoInquiryResponse(accountNumber, amountDue, "EGP");
    }

    public synchronized AquaCoPaymentResponse pay(String accountNumber, BigDecimal amount) {
        BigDecimal amountDue = bills.get(accountNumber);
        if (amountDue == null) {
            throw new AquaCoExceptionHandler.AquaCoException(
                    "AQUACO_ACCOUNT_NOT_FOUND",
                    "Account not found at AquaCo",
                    404);
        }
        if (amount == null || amount.signum() <= 0) {
            throw new AquaCoExceptionHandler.AquaCoException(
                    "AQUACO_INVALID_AMOUNT",
                    "Payment amount must be positive",
                    400);
        }
        if (amount.compareTo(amountDue) > 0) {
            throw new AquaCoExceptionHandler.AquaCoException(
                    "AQUACO_AMOUNT_EXCEEDS_BILL",
                    "Payment amount exceeds the amount due",
                    422);
        }

        BigDecimal remainingDue = amountDue.subtract(amount);
        bills.put(accountNumber, remainingDue);
        return new AquaCoPaymentResponse(
                accountNumber,
                "AQ-" + UUID.randomUUID(),
                "SUCCESS",
                amount,
                remainingDue);
    }
}
