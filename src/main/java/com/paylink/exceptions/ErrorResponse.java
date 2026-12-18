package com.paylink.exceptions;

import io.swagger.v3.oas.annotations.media.Schema;

/** Shared OpenAPI error payload matching {@link ApiExceptionHandler} responses. */
@Schema(name = "Error", description = "Standard error payload returned on 4xx responses")
public record ErrorResponse(
    @Schema(
            description = "Human-readable description of the error",
            example = "Payment amount 3.00 EGP is below the minimum of 5.00 EGP per payment")
        String error) {}
