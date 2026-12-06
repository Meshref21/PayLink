package com.paylink.account;

/**
 * Request body of POST /auth/login.
 */
public record LoginRequest(String phoneNumber, String password) {
}
