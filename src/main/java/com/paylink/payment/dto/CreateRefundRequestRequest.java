package com.paylink.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Customer's refund request on a Completed payment (FR-27). */
@Schema(description = "Customer refund request payload")
public record CreateRefundRequestRequest(
    @Schema(
            description = "Reason for requesting a refund (1-500 characters)",
            example = "Duplicate payment submitted for the wrong meter")
        @NotBlank(message = "reason is required")
        @Size(max = 500, message = "reason must be at most 500 characters")
        String reason) {}
