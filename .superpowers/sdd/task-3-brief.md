# Task 3: `login()` returns a JWT (replaces the session UUID)

Read this first — it is your requirements, with the exact values to use verbatim.

## Global Constraints (binding)

- ERD unchanged; no secrets committed; suite green at end of task (TDD: red → green → commit).
- Test command (cached Maven; PowerShell):
  `$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test`
- Commit messages: repo style + `(AI-assisted: Cursor/GLM)` attribution.

## Context from Tasks 1–2 (already merged)

- `JwtService` exists in `com.paylink.account` with `String encode(UUID userId, Role role,
  VerificationLevel verificationLevel)` (HS256, issuer `paylink`, 24 h expiry).
- `AuthService` currently has a `SessionStore sessions` field; `login()` returns
  `LoginResult(UUID token, User user)` built from `sessions.create(user.getId())`.
- `AuthServiceTest` currently mocks `SessionStore sessions` and stubs
  `sessions.create(user.getId())` → a UUID; `loginRejectsWrongPassword...` verifies
  `verify(sessions, never()).create(any());`.
- `LoginResponse` DTO lives in `src/main/java/com/paylink/dto/LoginResponse.java`
  (team moved DTOs there) with a `UUID token` field; `AuthController` passes
  `result.token()` into it — after this task `result.token()` is a String, so the DTO
  field must become `String`.

## Steps

**Step 1: Update `AuthServiceTest`** (`src/test/java/com/paylink/account/AuthServiceTest.java`)

- Replace `@Mock private SessionStore sessions;` with `@Mock private JwtService jwtService;`
  (remove the `SessionStore` import; `JwtService` is in the same package — no import needed).
- In `loginReturnsTokenForCorrectPassword`: remove `UUID token = UUID.randomUUID();` and the
  `when(sessions.create(user.getId()))` stub; add
  `when(jwtService.encode(user.getId(), user.getRole(), user.getVerificationLevel())).thenReturn("jwt-token");`
  and change the assertion to `assertThat(result.token()).isEqualTo("jwt-token");`
- In `loginRejectsWrongPasswordWithoutRevealingWhichFailed`: replace
  `verify(sessions, never()).create(any());` with
  `verify(jwtService, never()).encode(any(), any(), any());`

**Step 2: Run to verify it fails**

Run: `& $mvn -Dtest=AuthServiceTest test`
Expected: COMPILATION ERROR (AuthService has no `jwtService` field / `LoginResult` still UUID-based)

**Step 3: Update `src/main/java/com/paylink/account/AuthService.java`**

- Swap the `SessionStore sessions` field and constructor parameter for
  `JwtService jwtService` (remove the SessionStore import).
- Change `login()` to:

```java
  /** Logs in any role with phone + password; returns a signed JWT (design §3). */
  @Transactional(readOnly = true)
  public LoginResult login(String phoneNumber, String rawPassword) {
    User user =
        users
            .findByPhoneNumber(phoneNumber)
            .orElseThrow(
                () -> new InvalidCredentialsException("Unknown phone number or wrong password"));
    if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
      throw new InvalidCredentialsException("Unknown phone number or wrong password");
    }
    String token = jwtService.encode(user.getId(), user.getRole(), user.getVerificationLevel());
    return new LoginResult(token, user);
  }

  /** Login outcome: the signed JWT plus the logged-in user. */
  public record LoginResult(String token, User user) {}
```

- Remove the now-unused `import java.util.UUID;` only if nothing else in the file uses it
  (register() does not).

**Step 4: Update `src/main/java/com/paylink/dto/LoginResponse.java`** — change the token
field type (the suite will NOT compile until this is done):

```java
/** Response of POST /auth/login: the signed JWT plus who logged in. */
public record LoginResponse(
    String token, UUID userId, Role role, VerificationLevel verificationLevel) {}
```

**Step 5: Run the suite to green**

Run: `& $mvn test`
Expected: 24 tests, BUILD SUCCESS

**Step 6: Commit**

```bash
git add src/main/java/com/paylink/account/AuthService.java src/test/java/com/paylink/account/AuthServiceTest.java src/main/java/com/paylink/dto/LoginResponse.java
git commit -m "feat: login issues a signed JWT instead of an in-memory session id (AI-assisted: Cursor/GLM)"
```
