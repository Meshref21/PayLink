# Task 1 Report: Security foundation (dependencies + permissive filter chain)

## Status: DONE_WITH_CONCERNS

## What was changed

### 1. `pom.xml`
Added the three dependencies from the brief verbatim, after the H2 test block:

- `org.springframework.boot:spring-boot-starter-security`
- `org.springframework.boot:spring-boot-starter-oauth2-resource-server`
- `org.springframework.security:spring-security-test` (test scope)

with the brief's comment referencing `docs/jwt-auth-design.md`. Versions are managed by the
Spring Boot 3.5.0 parent (resolved to Spring Security 6.5.0 / nimbus-jose-jwt 9.37.3).

### 2. `src/main/java/com/paylink/config/SecurityConfig.java` (new file)
Created with the brief's exact filter chain code — CSRF disabled, STATELESS session policy,
`anyRequest().permitAll()` — with **one deliberate addition**: the class also implements
`WebMvcConfigurer` (all-default methods, zero runtime behavior change). Reason below.

## Deviation from the brief (and why it was necessary)

Following the brief verbatim made the suite RED, not green:

- `WalletControllerTest` is a `@WebMvcTest(WalletController.class)` slice. A `@WebMvcTest`
  slice does **not** component-scan a plain `@Configuration` class like `SecurityConfig`
  (verified against `WebMvcTypeExcludeFilter` in spring-boot-test-autoconfigure 3.5.0: a
  class is only admitted if it is assignable to / annotated as one of its include types —
  `ControllerAdvice`, `WebMvcConfigurer`, `Filter`, ... — or implements `SecurityFilterChain`).
- With `spring-boot-starter-security` on the classpath, the slice therefore auto-configured
  Spring Boot's *default* chain (HTTP Basic + CSRF). Result: the same 4-test class that
  passed before now returned 401 (GET, `WWW-Authenticate: Basic realm="Realm"`) and 403
  (POST, CSRF): 3 failures, `BUILD FAILURE`.
- Since the brief forbids touching anything but `pom.xml` and `SecurityConfig.java`, the fix
  lives in `SecurityConfig.java`: implementing `WebMvcConfigurer` puts the class inside the
  slice's default includes, so the slice registers *our* chain (permitAll, CSRF disabled)
  and Boot's default chain backs off (`@ConditionalOnMissingBean(SecurityFilterChain)`).
  This is a no-op in the full application context and also means every future
  `@WebMvcTest` slice exercises the real chain — which is exactly what Task 5 wants when
  routes are locked down.

## Test command (exactly as specified in Global Constraints)

```powershell
$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test
```

Run twice:
1. With the brief's verbatim code only → `Tests run: 22, Failures: 3, Errors: 0, Skipped: 0` → `BUILD FAILURE`
   (WalletControllerTest: expected 200/201/400, got 401/403/403).
2. After the `WebMvcConfigurer` fix → final output:

```
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  10.996 s
[INFO] Finished at: 2026-12-01T20:00:32+02:00
```

(Per-class: AuthServiceTest 5, PayLinkApplicationTests 1, WalletControllerTest 4,
WalletServiceTest 12 — all passing.)

## Commit

```
7534fb9 Added: Spring Security deps and stateless filter chain (transitional permitAll) (AI-assisted: Cursor/GLM)
```

Staged exactly `pom.xml` and `src/main/java/com/paylink/config/SecurityConfig.java`; nothing
else was committed (`.idea/` and `.superpowers/` remain untracked, untouched).

## Self-review

- ERD unchanged (no schema files touched). ✓
- No `@Data` on entities, no new DTOs. ✓
- No secrets introduced; nothing about `.env` relevant to this task. ✓
- Only the two permitted files were modified/created. ✓
- Suite green at end of task (22/22). ✓
- Commit message follows repo style and carries the AI-assisted tag. ✓
- Concern 1 (main): the `WebMvcConfigurer` implementation is a workaround for
  `@WebMvcTest` slice scanning. It is harmless but non-obvious; documented in the class
  javadoc. If the team prefers, the alternative is `@Import(SecurityConfig.class)` (or
  `@AutoConfigureMockMvc(addFilters = false)`) on each `@WebMvcTest` — but that requires
  touching test files, which the brief forbids for this task.
- Concern 2 (informational): `@WebMvcTest` slices now run through the real filter chain.
  Today it is permitAll so tests are unaffected; after Task 5 locks routes down, existing
  slices will need auth (e.g. `SecurityMockMvcRequestPostProcessors.jwt()`), which is
  presumably what the plan already accounts for (spring-security-test is now on the test
  classpath for exactly that).
