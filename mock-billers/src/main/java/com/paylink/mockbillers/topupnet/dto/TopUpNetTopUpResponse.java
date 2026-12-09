package com.paylink.mockbillers.topupnet.dto;

public record TopUpNetTopUpResponse(
    String transactionId,
    String referenceId,
    String status,
    String message) {}
