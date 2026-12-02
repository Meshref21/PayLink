package com.paylink.dto;

/** Request body of POST /auth/register (FR-1). */
public record RegisterRequest(
    String fullName, String phoneNumber, String email, String password) {}
