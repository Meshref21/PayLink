package com.paylink.mockbillers.topupnet.dto;

public record TopUpNetCallbackPayload(
    String referenceId,
    String transactionId,
    String status,
    String message) {}
