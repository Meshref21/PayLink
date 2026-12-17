package com.paylink.biller.electroco.dto;

public record ElectroCoV2BillResponse(
        String meterId,
        String accountName,
        long amountPiasters,
        String currencyCode,
        String billStatus) {
}
