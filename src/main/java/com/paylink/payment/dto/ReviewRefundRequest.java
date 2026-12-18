package com.paylink.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** Support Employee's optional note when approving or rejecting a refund request (FR-27). */
@Schema(description = "Optional review note when approving or rejecting a refund request")
public record ReviewRefundRequest(
    @Schema(
            description = "Optional support review note (max 500 characters)",
            example = "Approved after confirming reversal with biller",
            nullable = true)
        @Size(max = 500, message = "note must be at most 500 characters")
        String note) {}
