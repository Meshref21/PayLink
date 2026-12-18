package com.paylink.account;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** Response of POST /auth/login: the signed JWT plus who logged in. */
@Schema(description = "Authenticated session token and user summary")
public record LoginResponse(
    @Schema(description = "HS256 signed JWT bearer token", example = "eyJhbGciOiJIUzI1NiJ9...")
        String token,
    @Schema(description = "User UUID", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID userId,
    @Schema(description = "User role", example = "CUSTOMER") Role role,
    @Schema(description = "Account verification level", example = "BASIC")
        VerificationLevel verificationLevel) {}
