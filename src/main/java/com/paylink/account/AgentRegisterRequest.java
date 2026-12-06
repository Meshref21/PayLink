package com.paylink.account;

/**
 * Request body of POST /auth/register/agent (FR-17 onboarding).
 */
public record AgentRegisterRequest(
        String fullName, String phoneNumber, String email, String password, String agentCode) {
}
