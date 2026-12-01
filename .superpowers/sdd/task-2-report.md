# Task 2 Report — JwtService (HS256) — NEEDS_CONTEXT (3rd round)

## Status
NEEDS_CONTEXT. The planner's round-2 fix (`getClaimAsString`) was applied verbatim and the
test class now compiles and runs. But Step 6's expected `Tests run: 2, Failures: 0, Errors: 0`
still does not match reality: both tests fail at RUNTIME with
`JwtEncodingException: Failed to select a JWK signing key` (Tests run: 2, Failures: 0, Errors: 2).
The planner's round-1 correction (`JwtEncoderParameters.from(claims)` with no header) is
provably incompatible with the brief's HS256-only JWK set. Evidence below.

## Current file state (only the four brief-named files)
1. `src/test/resources/application.properties` — test secret appended (brief Step 1).
2. `src/main/resources/application.properties` — `${JWT_SECRET:...}` default appended (brief Step 2).
3. `src/test/java/com/paylink/account/JwtServiceTest.java` — brief Step 3 + planner's round-2 fix:
   ```java
   assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
   assertThat(jwt.getClaimAsString("ver")).isEqualTo("BASIC");
   ```
4. `src/main/java/com/paylink/account/JwtService.java` — brief Step 5 with planner's round-1 fix:
   ```java
   return encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
   ```
   Compiles, fails at runtime (see below).

## Exact commands and outputs

### Command used throughout (Steps 4/6/7)
```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn -Dtest=JwtServiceTest test
```

### Round 1: Step 4 red ✔ / Step 6 ✗ (brief's two-arg `encode` call — compile error)
### Round 2: Step 6 ✗ (brief's test — `assertThat(jwt.getClaim(...))` ambiguous, compile error)
### Round 3, Step 6 — compiles and runs, but 0/2 pass:
```
[ERROR] Tests run: 2, Failures: 0, Errors: 2, Skipped: 0, Time elapsed: 3.602 s <<< FAILURE! -- in com.paylink.account.JwtServiceTest
[ERROR] com.paylink.account.JwtServiceTest.tokenSignedWithDifferentSecretIsRejected -- Time elapsed: 0.248 s <<< ERROR!
org.springframework.security.oauth2.jwt.JwtEncodingException: An error occurred while attempting to encode the Jwt: Failed to select a JWK signing key
	at org.springframework.security.oauth2.jwt.NimbusJwtEncoder.selectJwk(NimbusJwtEncoder.java:152)
	at org.springframework.security.oauth2.jwt.NimbusJwtEncoder.encode(NimbusJwtEncoder.java:132)
	at com.paylink.account.JwtService.encode(JwtService.java:58)
[ERROR] com.paylink.account.JwtServiceTest.roundTripPreservesClaimsAndExpiresIn24h -- ... <<< ERROR!
(same JwtEncodingException from JwtService.encode(JwtService.java:58))
[INFO] Results:
[ERROR] Errors:
[ERROR]   JwtServiceTest.roundTripPreservesClaimsAndExpiresIn24h:34 » JwtEncoding ... Failed to select a JWK signing key
[ERROR]   JwtServiceTest.tokenSignedWithDifferentSecretIsRejected:48 » JwtEncoding ... Failed to select a JWK signing key
[INFO] Tests run: 2, Failures: 0, Errors: 2, Skipped: 0
... BUILD FAILURE
```
Both tests fail at the same production line (`JwtService.java:58`), i.e. the encoder itself
cannot pick the HS256 JWK. Not a test-environment issue.

## Root cause (verified against Spring Security 6.5.0 sources jar)
Read from
`C:\Users\pc\.m2\repository\org\springframework\security\spring-security-oauth2-jose\6.5.0\spring-security-oauth2-jose-6.5.0-sources.jar`:

`JwtEncoderParameters`:
```java
public static JwtEncoderParameters from(JwtClaimsSet claims) {
    Assert.notNull(claims, "claims cannot be null");
    return new JwtEncoderParameters(null, claims);   // header is NULL
}
```
`NimbusJwtEncoder`:
```java
private static final JwsHeader DEFAULT_JWS_HEADER = JwsHeader.with(SignatureAlgorithm.RS256).build();
...
public Jwt encode(JwtEncoderParameters parameters) {
    JwsHeader headers = parameters.getJwsHeader();
    if (headers == null) {
        headers = DEFAULT_JWS_HEADER;    // falls back to RS256
    }
    ...
private static JWKMatcher createJwkMatcher(JwsHeader headers) {
    ...
    if (JWSAlgorithm.Family.RSA.contains(jwsAlgorithm) || JWSAlgorithm.Family.EC.contains(jwsAlgorithm)) {
        return new JWKMatcher.Builder().keyType(KeyType.forAlgorithm(jwsAlgorithm))...  // RSA matcher
```
So with `from(claims)`, the encoder always attempts **RS256** (unless the claims set carries a
JWS alg hint, which `JwtClaimsSet` does not). The brief's JWK set contains only the HS256
`OctetSequenceKey`, the RSA-family matcher returns no key, and `selectJwk` throws
"Failed to select a JWK signing key". **The one-arg form can never select an HMAC key in 6.5.0.**

## Recommended fix (for the planner to approve — NOT applied, per instructions)
State HS256 explicitly in the JwsHeader (the brief's original intent; `JWSAlgorithm.HS256`
remains imported and used in the constructor anyway). Two-line change in `JwtService`:
```java
// add import:
import org.springframework.security.oauth2.jose.jws.JwsHeader;
// replace line 58 with:
return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(JWSAlgorithm.HS256).build(), claims))
    .getTokenValue();
```
(`JwtEncoderParameters.from(JwsHeader, JwtClaimsSet)` is the documented two-arg factory; either
`org.springframework.security.oauth2.jose.jws.JwsHeader.with(SignatureAlgorithm.HS256)` or
`.with(com.nimbusds.jose.JWSAlgorithm.HS256)` works — the Nimbus overload is fine since
`JWSAlgorithm` is already imported.)

## Self-review
- Applied exactly the planner's round-2 fix; nothing else changed.
- No files touched beyond the four named in the brief; no commit made (suite not green).
- Investigated the library source (read-only) to make this report definitive rather than
  speculative, so round 4 can be the last.

## What is needed to resume
1. Confirm the explicit-HS256-header fix above and correct the plan file.
2. Then: rerun `-Dtest=JwtServiceTest test` (expect 2/2 green), run full suite (`& $mvn test`,
   expect 24 tests, BUILD SUCCESS), and commit:
   ```
   git add src/main/java/com/paylink/account/JwtService.java src/test/java/com/paylink/account/JwtServiceTest.java src/main/resources/application.properties src/test/resources/application.properties
   git commit -m "feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)"
   ```

---

# APPENDED — Round 4 (after planner approved the explicit-HS256-header fix)

## Status (this round)
NEEDS_CONTEXT. The approved fix was applied exactly as quoted, but it does not compile:
the quoted package `org.springframework.security.oauth2.jose.jws.JwsHeader` does not exist in
Spring Security 6.5.0. The class lives in a different package. The plan file
(`docs/plans/2026-12-01-jwt-auth.md` line 259) contains the same wrong package, so code and
plan currently agree with each other but both reference a non-existent class.

## What was changed this round
`src/main/java/com/paylink/account/JwtService.java` — replaced the one-arg encode with the
planner-approved snippet, verbatim:
```java
JwtEncoderParameters params =
    JwtEncoderParameters.from(
        org.springframework.security.oauth2.jose.jws.JwsHeader.with(JWSAlgorithm.HS256).build(),
        claims);
return encoder.encode(params).getTokenValue();
```

## Exact command and output (Step 6 attempt)
Same command as before:
```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn -Dtest=JwtServiceTest test
```
```
[ERROR] /D:/coding/PayLink/src/main/java/com/paylink/account/JwtService.java:[60,57] cannot find symbol
  symbol:   class JwsHeader
  location: package org.springframework.security.oauth2.jose.jws
[INFO] 1 error
... BUILD FAILURE
```

## Verified facts (read-only, from spring-security-oauth2-jose-6.5.0-sources.jar)
- The ONLY `JwsHeader` class in 6.5.0 is `org/springframework/security/oauth2/jwt/JwsHeader.java`
  (package `org.springframework.security.oauth2.jwt`). There is no
  `org.springframework.security.oauth2.jose.jws.JwsHeader` in this version — which also matches
  the `NimbusJwtEncoder` source quoted in round 3, which uses `JwsHeader` unqualified from the
  `org.springframework.security.oauth2.jwt` package.
- Its factory: `public static Builder with(JwsAlgorithm jwsAlgorithm)` — `JWSAlgorithm.HS256`
  implements `JwsAlgorithm`, so `JwsHeader.with(JWSAlgorithm.HS256).build()` is valid once the
  correct package is used.
- (`org.springframework.security.oauth2.jose.jws.SignatureAlgorithm` DOES exist in this jar and
  also works as an argument — `JwsHeader.with(SignatureAlgorithm.HS256)` — if the planner
  prefers the Spring enum; the current import set would then need
  `org.springframework.security.oauth2.jose.jws.SignatureAlgorithm` added. Either resolves the
  compile error with identical semantics.)

## Minimal correction needed (one token — for planner to approve)
In `JwtService.java` (and in the plan file, line 259), change the package qualifier from
`org.springframework.security.oauth2.jose.jws.JwsHeader` to
`org.springframework.security.oauth2.jwt.JwsHeader`. Everything else in the approved snippet
stays exactly as-is:
```java
JwtEncoderParameters params =
    JwtEncoderParameters.from(
        org.springframework.security.oauth2.jwt.JwsHeader.with(JWSAlgorithm.HS256).build(),
        claims);
return encoder.encode(params).getTokenValue();
```

## Self-review (this round)
- Applied the approved snippet verbatim; the only mismatch is the package qualifier that both
  the snippet and the plan inherited from my round-3 proposal (my error there — reported
  candidly).
- No other files touched; no commit made (suite not green).

## What is needed to resume (round 5)
1. Approve the one-token package correction in code + plan.
2. Rerun `-Dtest=JwtServiceTest test` (expect 2/2 green) → full suite (`& $mvn test`, expect
   24 green, BUILD SUCCESS) → commit:
   ```
   git add src/main/java/com/paylink/account/JwtService.java src/test/java/com/paylink/account/JwtServiceTest.java src/main/resources/application.properties src/test/resources/application.properties
   git commit -m "feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)"
   ```

---

# APPENDED — Round 5 (after planner approved the jwt-package correction)

## Status (this round)
NEEDS_CONTEXT. The one-token package correction (`jose.jws.JwsHeader` → `jwt.JwsHeader`) was
applied and the package issue is resolved, but a NEW compile error appeared: the argument type
is wrong. The new `org.springframework.security.oauth2.jwt.JwsHeader.with(...)` takes Spring's
own `org.springframework.security.oauth2.jose.jws.JwsAlgorithm` interface — NOT Nimbus's
`com.nimbusds.jose.JWSAlgorithm`. My round-4 report wrongly claimed `JWSAlgorithm.HS256` would
be accepted; that was my verification error and I own it.

## What was changed this round
`src/main/java/com/paylink/account/JwtService.java` — only the package qualifier, per the
planner's instruction:
```java
org.springframework.security.oauth2.jwt.JwsHeader.with(JWSAlgorithm.HS256).build(),
```

## Exact command and output (Step 6 attempt)
Same command as previous rounds:
```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn -Dtest=JwtServiceTest test
```
```
[ERROR] /D:/coding/PayLink/src/main/java/com/paylink/account/JwtService.java:[60,80] incompatible types: com.nimbusds.jose.JWSAlgorithm cannot be converted to org.springframework.security.oauth2.jose.jws.JwsAlgorithm
[INFO] 1 error
... BUILD FAILURE
```

## Verified facts (read-only, from spring-security-oauth2-jose-6.5.0-sources.jar)
- `org.springframework.security.oauth2.jwt.JwsHeader`:
  `public static Builder with(JwsAlgorithm jwsAlgorithm)` — the parameter is Spring's
  `org.springframework.security.oauth2.jose.jws.JwsAlgorithm` interface.
- `org.springframework.security.oauth2.jose.jws.SignatureAlgorithm` implements `JwsAlgorithm`
  but contains ONLY RSA/EC/PSS constants (RS256…PS512) — it has NO HS256 constant.
- `org.springframework.security.oauth2.jose.jws.MacAlgorithm` implements `JwsAlgorithm` and
  declares `HS256(JwsAlgorithms.HS256)` (also HS384/HS512).
- So the algorithm argument for HS256 must be `org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256`.
  Corroboration: `NimbusJwtEncoder` itself builds its default header via
  `JwsHeader.with(SignatureAlgorithm.RS256)` — same Spring-side type family.

## Exact fix needed (for planner to approve — NOT applied, per instructions)
Replace the argument `JWSAlgorithm.HS256` with Spring's `MacAlgorithm.HS256`. Everything else
stays as applied (fully-qualified, no new imports needed — `JWSAlgorithm` remains used in the
constructor for the JWK):
```java
JwtEncoderParameters params =
    JwtEncoderParameters.from(
        org.springframework.security.oauth2.jwt.JwsHeader.with(
            org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(),
        claims);
return encoder.encode(params).getTokenValue();
```
Note: the plan file should be corrected the same way (its Step-5 snippet currently uses
`JWSAlgorithm.HS256` with the `jwt.JwsHeader` package, which cannot compile).

## Self-review (this round)
- Applied exactly the planner's one-token correction; nothing else changed.
- No other files touched; no commit made (suite not green).
- This round's report is fully source-verified (class, factory signature, enum constants), so
  the next snippet should be the final one.

## What is needed to resume (round 6)
1. Approve the `MacAlgorithm.HS256` argument correction in code + plan.
2. Rerun `-Dtest=JwtServiceTest test` (expect 2/2 green) → full suite (`& $mvn test`, expect
   24 green, BUILD SUCCESS) → commit:
   ```
   git add src/main/java/com/paylink/account/JwtService.java src/test/java/com/paylink/account/JwtServiceTest.java src/main/resources/application.properties src/test/resources/application.properties
   git commit -m "feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)"
   ```

---

# APPENDED — Round 6 (after planner approved the MacAlgorithm.HS256 argument)

## Status (this round)
NEEDS_CONTEXT — but nearly there: `JwtService` is now correct and 1 of 2 tests passes.
`tokenSignedWithDifferentSecretIsRejected` PASSED (the HS256 sign/verify/crypto wiring works).
`roundTripPreservesClaimsAndExpiresIn24h` fails at its OWN assertion — the token decodes fine,
but the brief's test calls `jwt.getIssuer()`, which Spring's `JwtClaimAccessor.getIssuer()`
implements as `getClaimAsURL(...)` and throws when the issuer is a plain string
(`paylink` per the design spec) rather than a URL.

## What was changed this round
`src/main/java/com/paylink/account/JwtService.java` — only the argument, per the planner:
```java
JwtEncoderParameters params =
    JwtEncoderParameters.from(
        org.springframework.security.oauth2.jwt.JwsHeader.with(
            org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(),
        claims);
return encoder.encode(params).getTokenValue();
```

## Exact command and output (Step 6 attempt)
Same command as previous rounds:
```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn -Dtest=JwtServiceTest test
```
```
[ERROR] Tests run: 2, Failures: 0, Errors: 1, Skipped: 0, Time elapsed: 3.727 s <<< FAILURE! -- in com.paylink.account.JwtServiceTest
[ERROR] com.paylink.account.JwtServiceTest.roundTripPreservesClaimsAndExpiresIn24h -- Time elapsed: 0.009 s <<< ERROR!
java.lang.IllegalArgumentException: Unable to convert claim 'iss' of type 'class java.lang.String' to URL.
	at org.springframework.util.Assert.notNull(Assert.java:200)
	at org.springframework.security.oauth2.core.ClaimAccessor.getClaimAsURL(ClaimAccessor.java:126)
	at org.springframework.security.oauth2.jwt.JwtClaimAccessor.getIssuer(JwtClaimAccessor.java:45)
	at com.paylink.account.JwtServiceTest.roundTripPreservesClaimsAndExpiresIn24h(JwtServiceTest.java:39)
[INFO] Tests run: 2, Failures: 0, Errors: 1, Skipped: 0
... BUILD FAILURE
```
Test file line 39 is exactly:
```java
assertThat(jwt.getIssuer().toString()).isEqualTo("paylink");
```
The decode itself succeeded (`decode(token)` returned before line 39 threw), and the OTHER
test — including issuer validation through `JwtValidators.createDefaultWithIssuer("paylink")` —
passed, so the production issuer value and signing are sound.

## Root cause
`Jwt.getIssuer()` is typed `URL` (via `JwtClaimAccessor.getIssuer()` →
`ClaimAccessor.getClaimAsURL()`), which hard-requires the `iss` claim to be convertible to a
URL. The design spec (docs/jwt-auth-design.md §2) fixes the issuer as the bare string
`paylink`, so `getIssuer()` can never work for this token. The production code is fine; the
brief's test uses the wrong accessor — same class of defect as round 2.

## Exact fix needed (for planner to approve — NOT applied, per instructions)
In `JwtServiceTest.java` line 39, replace the accessor with the string claim accessor,
consistent with the `getClaimAsString` pattern already used on lines 40–41:
```java
assertThat(jwt.getClaimAsString("iss")).isEqualTo("paylink");
```
(No production or plan-text change beyond this one test line; the plan's Step-3 snippet
should be corrected to match.)

## Self-review (this round)
- Applied exactly the approved argument change; nothing else changed.
- No other files touched; no commit made (suite not green).
- Evidence is conclusive (stack trace points at the test's own line 39; decode succeeded).

## What is needed to resume (round 7)
1. Approve the one-line test fix above and correct the plan's Step-3 snippet.
2. Rerun `-Dtest=JwtServiceTest test` (expect 2/2 green) → full suite (`& $mvn test`, expect
   24 green, BUILD SUCCESS) → commit:
   ```
   git add src/main/java/com/paylink/account/JwtService.java src/test/java/com/paylink/account/JwtServiceTest.java src/main/resources/application.properties src/test/resources/application.properties
   git commit -m "feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)"
   ```

---

# APPENDED — Round 7: CLOSURE (Step 6 + Step 7 green, committed)

## Status
DONE. All planner-approved corrections were applied and the full TDD cycle completed:
red (verified in round 1) → green → full suite green → committed.

## What was changed (final state of the commit)
Commit `fc1cfbeff77073530c93332bb2a4e70744d6e57c` on branch `feature/jwt-auth` — exactly the
four brief-named files, 130 insertions:

1. `src/test/resources/application.properties` — appended (brief Step 1, verbatim):
   ```properties
   # Fixed 32-byte Base64 secret so tests are deterministic (dev/prod use JWT_SECRET env var)
   jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=
   ```
2. `src/main/resources/application.properties` — appended (brief Step 2, verbatim):
   ```properties
   # JWT signing secret (HS256, Base64, >=32 bytes). Set JWT_SECRET in .env / compose.
   jwt.secret=${JWT_SECRET:ZGV2LW9ubHktc2VjcmV0LTMyLWJ5dGVzLWNoYW5nZS1tZQ==}
   ```
3. `src/test/java/com/paylink/account/JwtServiceTest.java` (new, 54 lines) — brief Step 3
   verbatim plus the two planner-approved accessor corrections:
   - line 39: `assertThat(jwt.getClaimAsString("iss")).isEqualTo("paylink");`
     (was `jwt.getIssuer().toString()` — throws on non-URL issuer)
   - lines 40–41: `jwt.getClaimAsString("role")` / `jwt.getClaimAsString("ver")`
     (was ambiguous `jwt.getClaim(...)` with generic `<T> T` return)
4. `src/main/java/com/paylink/account/JwtService.java` (new, 70 lines) — brief Step 5
   verbatim plus the planner-approved `encode(...)` body correction (explicit HS256 header;
   NimbusJwtEncoder 6.5.0 falls back to an RS256 default header when none is given, which
   cannot select an HMAC JWK):
   ```java
   JwtEncoderParameters params =
       JwtEncoderParameters.from(
           org.springframework.security.oauth2.jwt.JwsHeader.with(
               org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(),
           claims);
   return encoder.encode(params).getTokenValue();
   ```

## Exact final test commands and output lines

### Step 6 — targeted test
```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn -Dtest=JwtServiceTest test
```
Final lines:
```
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 3.766 s -- in com.paylink.account.JwtServiceTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

### Step 7 — full suite
```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test
```
Final lines:
```
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 -- in com.paylink.account.AuthServiceTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 3.216 s -- in com.paylink.account.JwtServiceTest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.paylink.PayLinkApplicationTests
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.paylink.wallet.WalletControllerTest
[INFO] Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in com.paylink.wallet.WalletServiceTest
[INFO] Tests run: 24, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```
24 tests (22 pre-existing + 2 new) — matches the brief's expectation exactly.

### Commit
```
git add src/main/java/com/paylink/account/JwtService.java src/test/java/com/paylink/account/JwtServiceTest.java src/main/resources/application.properties src/test/resources/application.properties
git commit -m "feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)"
```
Result:
```
[feature/jwt-auth fc1cfbe] feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)
 4 files changed, 130 insertions(+)
```
Full hash: `fc1cfbeff77073530c93332bb2a4e70744d6e57c`. `git show --stat` confirms exactly the
four brief-named files; the planner's own `docs/plans/...` edits and untracked `.idea/`,
`.superpowers/` were deliberately left out of the commit.

## Self-review
- **Interfaces (Task 3/4 contract)**: `String encode(UUID, Role, VerificationLevel)`,
  `SecretKey key()`, package-visible `static final String ISSUER = "paylink"` — all present.
- **Design §2 conformance**: HS256 (explicit header + HS256 JWK), issuer `paylink`,
  sub = user UUID, `role`/`ver` = enum names, expiry = issuedAt + 24 h.
- **Secrets**: real secret only in test properties (fixed deterministic value per brief);
  main config uses `${JWT_SECRET:...}` env fallback, no secret hardcoded beyond the
  brief-specified dev-only default. `.env`/`.env.example` untouched (not in this task's scope).
- **No `@Data` on entities, no new tables/columns** — nothing beyond the four files.
- **Test hygiene**: wrong-secret test proves signature rejection; round-trip proves claims,
  issuer, and ≥23 h expiry margin.
- **Process deviations**: none beyond the five planner-ratified corrections, each applied
  verbatim and documented in the round sections above. The only code the brief got wrong was
  the `encode` call form; the only test defects were the three accessor/ambiguity lines.

## History summary (corrections ratified by planner, in order)
1. Round 1: brief's `encode(params, JWSAlgorithm)` — invalid overload → compile error.
2. Round 2: `assertThat(jwt.getClaim(...))` — AssertJ ambiguity → compile error.
3. Round 3: `from(claims)` alone → NimbusJwtEncoder RS256 default → runtime JwtEncodingException.
4. Round 4: `jose.jws.JwsHeader` package doesn't exist in 6.5.0 → compile error.
5. Round 5: `JWSAlgorithm.HS256` not a Spring `JwsAlgorithm` → compile error; correct arg is
   `jose.jws.MacAlgorithm.HS256`.
6. Round 6: `jwt.getIssuer()` requires URL issuer → IllegalArgumentException; correct accessor
   is `getClaimAsString("iss")`.
7. Round 7: green across the board, committed.