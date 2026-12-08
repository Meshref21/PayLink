package com.paylink.mockbillers.aquaco.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import java.math.BigDecimal;

@JacksonXmlRootElement(localName = "AquaCoPaymentResponse")
public record AquaCoPaymentResponse(
        String accountNumber,
        String transactionId,
        String status,
        BigDecimal amountPaid,
        BigDecimal amountDue) {
}
