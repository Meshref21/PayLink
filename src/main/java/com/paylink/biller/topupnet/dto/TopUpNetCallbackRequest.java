package com.paylink.biller.topupnet.dto;

import jakarta.validation.constraints.NotBlank;

/** Asynchronous callback payload posted by TopUpNet to PayLink. */
public record TopUpNetCallbackRequest(
    @NotBlank String referenceId,
    String transactionId,
    @NotBlank String status,
    String message) {}
