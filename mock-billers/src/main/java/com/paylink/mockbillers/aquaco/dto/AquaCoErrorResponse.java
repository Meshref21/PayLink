package com.paylink.mockbillers.aquaco.dto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

@JacksonXmlRootElement(localName = "AquaCoError")
public record AquaCoErrorResponse(String errorCode, String message) {
}
