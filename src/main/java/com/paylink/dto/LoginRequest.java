package com.paylink.dto;

/** Request body of POST /auth/login. */
public record LoginRequest(String phoneNumber, String password) {}
