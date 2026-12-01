# JWT Authentication — Design (approved 2026-12-01)

Replaces the in-memory `SessionStore` placeholder with stateless JWT authentication
using Spring Security. **ERD impact: none** — no tables or columns change; the
in-memory session placeholder is deleted, not replaced by storage.

## 1. Dependencies (all Spring-official, no third-party libraries)

| Artifact | Scope | Purpose |
| :--- | :--- | :--- |
| `spring-boot-starter-security` | compile | Security filter chain |
| `spring-boot-starter-oauth2-resource-server` | compile | Native JWT validation (`NimbusJwtDecoder`) and issuing (`NimbusJwtEncoder` from the jose module it brings) |
| `spring-security-test` | test | `jwt()` request post-processor for controller tests |

## 2. Token design

- **Signing:** HS256 with a symmetric secret from configuration: `jwt.secret=${JWT_SECRET}`
  (env var; same "values in config, not code" pattern as fees/limits, brief §2.6).
  The secret must be ≥ 256 bits; `.env.example` documents generating one.
- **Claims:** `sub` = user UUID; `role` (CUSTOMER/AGENT/ADMIN/SUPPORT);
  `ver` (BASIC/VERIFIED). Role/verification are convenience claims for later
  role-based rules (W3.3) — the DB stays the source of truth.
- **Expiry:** 24 hours.
- **Issuer:** `paylink` — validated by the decoder.

## 3. Who does what

- **Issuing:** `AuthService.login()` encodes the JWT via a new `JwtService`
  (account package) using `NimbusJwtEncoder` with the secret key.
- **Validating:** Spring Security validates signature, expiry and issuer on every
  request *before* controllers run. Controllers no longer do any auth:
  `WalletController` receives the authenticated `Jwt` principal and reads the subject.
- **Deleted:** `SessionStore`, `InvalidSessionException`, and the manual
  `requireUserId()` header parsing in `WalletController`.

## 4. Security rules (`SecurityConfig`)

- Stateless sessions (`SessionCreationPolicy.STATELESS`) — no server memory.
- `permitAll`: `POST /auth/register`, `POST /auth/login`, `GET /actuator/health`.
- Everything else: authenticated.
- Missing/invalid/expired/tampered token → Spring's own 401 with a JSON body;
  no hand-mapped exceptions for auth anymore.

## 5. API change (one visible difference)

Header changes from `X-Auth-Token: <uuid>` to the standard
`Authorization: Bearer <jwt>`. Demo flow: `register` → `login` (returns JWT) →
`Authorization: Bearer <jwt>` on `/wallet/*`. README and demo script must be updated
in the same change.

## 6. Testing

- `JwtService` unit test: encode → decode round-trip preserves claims; a token
  signed with a different secret is rejected.
- `AuthServiceTest`: login returns a decodable JWT (replaces the UUID-token assertion).
- `WalletControllerTest`: uses Spring Security's `jwt()` post-processor with a
  fabricated `sub` claim instead of stubbing `SessionStore`.
- New integration-level test: expired or tampered token → 401.

## 7. Risks

- **Learning curve:** the SecurityConfig filter-chain concepts are new to the team;
  budget ~half a day of debugging "why is everything 401".
- **Blast radius:** every existing test and manual curl command using `X-Auth-Token`
  changes in this same PR.
- **Secret management:** the token secret must not be committed; lives in `.env`
  (gitignored) with `.env.example` documenting it.

## 8. Extra-things ledger (per team rule "ask before adding")

New dependencies (3, listed above) and one config key (`jwt.secret`) — approved with
this design on 2026-12-01. No ERD change. Removes: `SessionStore`,
`InvalidSessionException` (the previously approved in-memory placeholder).

## 9. Amendment (2026-12-01, team decision): method-level role security

Team decision after final review: add **`@PreAuthorize` role rules** on endpoints via
`@EnableMethodSecurity` (chosen option A; identity remains `@AuthenticationPrincipal Jwt`).

- New bean `JwtAuthenticationConverter`: reads the **`role`** claim (Spring's default
  converter reads `scope`/`scp` only) with prefix `ROLE_` → `hasRole('CUSTOMER')` works.
- `WalletController` endpoints: `@PreAuthorize("hasAnyRole('CUSTOMER', 'AGENT')")`.
- `SecurityConfig` gains `@EnableMethodSecurity`; the converter is wired into
  `.oauth2ResourceServer(oauth2 -> oauth2.jwt(...))`.
- Test impact: `jwt()` post-processors must grant `ROLE_CUSTOMER`; a new test proves
  `ROLE_ADMIN` → 403.
