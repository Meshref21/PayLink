package com.paylink.mockbillers.electroco.dto;

import java.math.BigDecimal;

public record BillInquiryResponse(
        String meterNumber,
        String customerName,
        BigDecimal amountDue,
        String currency,
        String status) {
}
