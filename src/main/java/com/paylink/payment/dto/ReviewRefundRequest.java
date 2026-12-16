package com.paylink.payment.dto;

import jakarta.validation.constraints.Size;

/** Support Employee's optional note when approving or rejecting a refund request (FR-27). */
public record ReviewRefundRequest(
    @Size(max = 500, message = "note must be at most 500 characters") String note) {}
