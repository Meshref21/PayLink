package com.paylink.biller.electroco.dto;

import java.math.BigDecimal;

public record ElectroCoBillInquiryResponse(
        String meterNumber,
        String customerName,
        BigDecimal amountDue,
        String currency,
        String status) {
}
