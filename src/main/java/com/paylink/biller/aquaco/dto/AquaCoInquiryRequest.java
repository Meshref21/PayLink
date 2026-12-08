package com.paylink.biller.aquaco.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

@JacksonXmlRootElement(localName = "AquaCoInquiryRequest")
public record AquaCoInquiryRequest(String accountNumber) {
}
