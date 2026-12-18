package com.paylink.support.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request payload for support account block/unblock actions. */
@Schema(description = "Reason for blocking or unblocking an account")
public record SupportActionRequest(
    @Schema(
            description = "Mandatory audit reason (1-255 characters)",
            example = "Customer requested temporary account lock")
        @NotBlank
        @Size(max = 255)
        String reason) {}
