package com.paylink.account;

import java.util.UUID;

/** Verification level; determines the daily payment limit (brief §2.6). */
public enum VerificationLevel {
  BASIC,
  VERIFIED;

    /** Request body of POST /auth/register/agent (FR-17 onboarding). */
    public static record AgentRegisterRequest(
        String fullName, String phoneNumber, String email, String password, String agentCode) {}

  /** Response of POST /auth/login: the signed JWT plus who logged in. */
  public static record LoginResponse(
          String token, UUID userId, Role role, VerificationLevel verificationLevel) {}
}
