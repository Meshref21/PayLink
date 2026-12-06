package com.paylink.account;

/**
 * Request body of POST /auth/register (FR-1).
 */
public record RegisterRequest(
        String fullName, String phoneNumber, String email, String password) {
}
