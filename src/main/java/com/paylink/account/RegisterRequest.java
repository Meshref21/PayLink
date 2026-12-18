package com.paylink.account;

import io.swagger.v3.oas.annotations.media.Schema;

/** Request body of POST /auth/register (FR-1). */
@Schema(description = "Customer registration request")
public record RegisterRequest(
    @Schema(description = "Customer full name", example = "Test Customer") String fullName,
    @Schema(description = "Unique Egyptian mobile phone number", example = "01000000000")
        String phoneNumber,
    @Schema(description = "Optional unique email address", example = "customer@example.com")
        String email,
    @Schema(description = "Plaintext password (hashed at rest)", example = "Strong-pass-123")
        String password) {}
