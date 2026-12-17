package com.paylink.mockbillers.electroco.dto;

public record BillInquiryV2Response(
        String meterId,
        String accountName,
        long amountPiasters,
        String currencyCode,
        String billStatus) {
}
