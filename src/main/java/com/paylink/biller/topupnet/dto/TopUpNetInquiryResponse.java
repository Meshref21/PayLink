package com.paylink.biller.topupnet.dto;

/** Inquiry response payload returned by TopUpNet. */
public record TopUpNetInquiryResponse(
    String phoneNumber,
    String carrier,
    boolean eligible,
    String status,
    String message) {}
