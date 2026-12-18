package com.paylink.biller.topupnet.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Asynchronous callback payload posted by TopUpNet to PayLink. */
@Schema(description = "Asynchronous TopUpNet payment result webhook payload")
public record TopUpNetCallbackRequest(
    @Schema(
            description = "PayLink payment referenceCode sent to TopUpNet",
            example = "PAY-7d9c2a44-5b1f-4c72-9c3d-1234567890ab")
        @NotBlank
        String referenceId,
    @Schema(
            description = "External TopUpNet transaction ID",
            example = "TUN-TX-001",
            nullable = true)
        String transactionId,
    @Schema(
            description = "TopUpNet outcome status",
            allowableValues = {"SUCCESS", "FAILED"},
            example = "SUCCESS")
        @NotBlank
        String status,
    @Schema(
            description = "Optional status or failure message from TopUpNet",
            example = "Top-up delivered",
            nullable = true)
        String message) {}
