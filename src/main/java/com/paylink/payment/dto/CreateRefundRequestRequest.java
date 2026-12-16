package com.paylink.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Customer's refund request on a Completed payment (FR-27). */
public record CreateRefundRequestRequest(
    @NotBlank(message = "reason is required")
        @Size(max = 500, message = "reason must be at most 500 characters")
        String reason) {}
