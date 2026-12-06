package com.paylink.account;

import java.util.UUID;

/**
 * Response of POST /auth/login: the signed JWT plus who logged in.
 */
public record LoginResponse(
        String token, UUID userId, Role role, VerificationLevel verificationLevel) {
}
