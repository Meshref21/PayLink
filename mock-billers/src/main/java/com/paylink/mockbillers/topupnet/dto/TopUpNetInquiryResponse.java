package com.paylink.mockbillers.topupnet.dto;

public record TopUpNetInquiryResponse(
    String phoneNumber,
    String carrier,
    boolean eligible,
    String status,
    String message) {}
