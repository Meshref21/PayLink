package com.paylink.account;

import io.swagger.v3.oas.annotations.media.Schema;

/** Request body of POST /auth/login. */
@Schema(description = "Login credentials")
public record LoginRequest(
    @Schema(description = "Registered phone number", example = "01000000000")
        String phoneNumber,
    @Schema(description = "Account password", example = "Strong-pass-123") String password) {}
