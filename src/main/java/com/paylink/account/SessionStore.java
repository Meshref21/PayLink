package com.paylink.account;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory token → userId store. Good enough for the phase-2 demo flow
 * (register → login → use the token); a restart loses sessions, which is
 * acceptable and documented. Replace with real session/JWT handling if time
 * permits — nothing outside this class knows how tokens are stored.
 */
@Component
public class SessionStore {

  private final Map<UUID, UUID> tokenToUserId = new ConcurrentHashMap<>();

  /** Creates a session token for the user. */
  public UUID create(UUID userId) {
    UUID token = UUID.randomUUID();
    tokenToUserId.put(token, userId);
    return token;
  }

  /** Returns the userId for a valid token, or null if unknown/expired. */
  public UUID resolve(UUID token) {
    return token == null ? null : tokenToUserId.get(token);
  }
}
