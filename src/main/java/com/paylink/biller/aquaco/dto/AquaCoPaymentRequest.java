package com.paylink.biller.aquaco.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import java.math.BigDecimal;

@JacksonXmlRootElement(localName = "AquaCoPaymentRequest")
public record AquaCoPaymentRequest(String accountNumber, BigDecimal amount) {
}
