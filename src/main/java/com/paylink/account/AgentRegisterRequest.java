package com.paylink.account;

import io.swagger.v3.oas.annotations.media.Schema;

/** Request body of POST /auth/register/agent (FR-17 onboarding). */
@Schema(description = "Agent registration request")
public record AgentRegisterRequest(
    @Schema(description = "Agent full name", example = "Test Agent") String fullName,
    @Schema(description = "Unique phone number", example = "01000000002") String phoneNumber,
    @Schema(description = "Optional unique email address", example = "agent@example.com")
        String email,
    @Schema(description = "Plaintext password", example = "Strong-pass-123") String password,
    @Schema(description = "Unique agent code", example = "AG-TEST-01") String agentCode) {}
