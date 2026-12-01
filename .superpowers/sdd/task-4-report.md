# Task 4 Report — Resource-server validation + Bearer + delete SessionStore

**Status: NEEDS_CONTEXT** (all brief steps applied; suite is 23 pass / 1 error, expected 24 green — the plan's Step 1 and Step 4 are mutually contradictory; no commit made)

## What was applied (all six brief steps)

1. **`SecurityConfig`** — added `JwtDecoder` bean built directly from `${jwt.secret}`
   (NOT via injected `JwtService`), `NimbusJwtDecoder` + `JwtValidators.createDefaultWithIssuer(JwtService.ISSUER)`;
   added `.oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))` after
   `sessionManagement(...)`; updated the now-stale transitional javadoc. `authorizeHttpRequests`
   left as `anyRequest().permitAll()` exactly per the brief / plan (Task 5 owns the lockdown).
2. **`WalletController`** — both endpoints now take `@AuthenticationPrincipal Jwt`;
   `SessionStore` field, constructor param, `requireUserId`, and header imports removed;
   added `userIdFrom(Jwt)` helper exactly as specified.
3. **Deletions** — `git rm` of `com/paylink/account/SessionStore.java` and
   `com/paylink/wallet/InvalidSessionException.java` succeeded; removed the
   `InvalidSessionException` handler method + import from `ApiExceptionHandler`.
4. **`WalletControllerTest`** — rewritten to the brief's verbatim target content
   (`jwt()` post-processor on every authenticated request, `noTokenIsUnauthorized` replaces
   `unknownTokenIsUnauthorized`, `SessionStore` mock removed).
5. **Suite run** — `& $mvn test` with the cached Maven 3.9.9.
6. **Commit** — **NOT done** (suite not green).

## Deviation already taken (compile necessity, flagging for review)

`JwtService.ISSUER` is declared **package-private** (`static final String ISSUER`) in
`com.paylink.account`, but the brief's `SecurityConfig` (package `com.paylink.config`)
references `JwtService.ISSUER` — this does not compile as written. I changed the constant to
`public static final String ISSUER = "paylink";` (one word). No other consumers exist
(grep: only `JwtService` itself used it). Alternative would be hardcoding `"paylink"` in
`SecurityConfig`, which contradicts the brief's explicit instruction to reference `JwtService.ISSUER`.

## The blocker: plan contradiction, root-caused

**Expected (brief Step 5 / plan line 479):** 24 tests, BUILD SUCCESS — with
`authorizeHttpRequests(anyRequest().permitAll())` still in place (route lockdown is Task 5 Step 1, plan line 503–516).

**Reality:** 23 pass, 1 error — `WalletControllerTest.noTokenIsUnauthorized`.

**Root cause (from surefire stack trace, not conjecture):** with no Bearer token,
`BearerTokenAuthenticationFilter` passes the request through unauthenticated, the
`AnonymousAuthenticationFilter` supplies an anonymous authentication, and `permitAll()`
authorizes it — so the request reaches the controller, where
`@AuthenticationPrincipal Jwt principal` is `null`:

```
Caused by: java.lang.NullPointerException: Cannot invoke
"org.springframework.security.oauth2.jwt.Jwt.getSubject()" because "principal" is null
  at com.paylink.wallet.WalletController.userIdFrom(WalletController.java:54)
  at com.paylink.wallet.WalletController.balance(WalletController.java:34)
  ... (request processed through the real filter chain incl. BearerTokenAuthenticationFilter)
at com.paylink.wallet.WalletControllerTest.noTokenIsUnauthorized(WalletControllerTest.java:67)
```

A 401 can only come from the resource server's authentication entry point, which fires on
authorization failure — impossible under `permitAll()`. So `noTokenIsUnauthorized` returning
401 and `permitAll()` surviving until Task 5 cannot both hold. No errata/evolution note
exists in `docs/plans/2026-12-01-jwt-auth.md` (searched for evolution/errata/anonymous).

## Candidate resolutions (for the parent to choose)

1. **Pull Task 5 Step 1 forward into Task 4:** change `authorizeHttpRequests` in
   `SecurityConfig` to `.anyRequest().authenticated()` (the auth/register, /auth/login,
   /actuator/health `permitAll()` matchers can come with it or stay in Task 5). I verified the
   remaining 4 test classes don't hit authenticated web endpoints (`AuthServiceTest` is plain
   Mockito, `JwtServiceTest`/`PayLinkApplicationTests` are context tests, `WalletServiceTest`
   is a unit test), so this makes the suite green now, and Task 5's lockdown step becomes a
   no-op. Minimal, but reorders plan work.
2. **Drop/skip `noTokenIsUnauthorized` from Task 4** and let Task 5's `AuthIntegrationTest`
   prove the 401 after lockdown (its plan text already covers the 401 expectation). Keeps task
   boundaries intact; loses one test until Task 5.

Per instructions I did not improvise. Working tree currently holds all Task 4 changes,
uncommitted (`git status`: M SecurityConfig, WalletController, ApiExceptionHandler,
JwtService, WalletControllerTest; D SessionStore.java, InvalidSessionException.java; plus
pre-existing M docs/plans/... and untracked .idea/, .superpowers/).

## Verification evidence

- Maven: `Tests run: 24, Failures: 0, Errors: 1` — only `noTokenIsUnauthorized` fails;
  everything else (including the three rewritten `jwt()`-based wallet tests and the slice
  context loading `SecurityConfig` + the new decoder bean) passes.
- Full files: `SecurityConfig`, `WalletController`, `WalletControllerTest` match the brief
  verbatim (modulo the javadoc refresh and `public` on `ISSUER`).
