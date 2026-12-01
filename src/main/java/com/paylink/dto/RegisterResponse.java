package com.paylink.dto;

import com.paylink.account.Role;
import com.paylink.account.VerificationLevel;
import java.util.UUID;

/** Response of POST /auth/register. Never exposes the password hash. */
public record RegisterResponse(
    UUID id, String fullName, Role role, VerificationLevel verificationLevel) {}
