package com.paylink.biller.aquaco.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import java.math.BigDecimal;

@JacksonXmlRootElement(localName = "AquaCoInquiryResponse")
public record AquaCoInquiryResponse(
        String accountNumber,
        BigDecimal amountDue,
        String currency) {
}
