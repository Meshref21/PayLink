# Task 4: Resource-server validation + `Authorization: Bearer` + delete `SessionStore`

Read this first — it is your requirements, with the exact values to use verbatim.

## Global Constraints (binding)

- ERD unchanged; no secrets committed; suite green at end of task (TDD: red → green → commit).
- Test command (cached Maven; PowerShell):
  `$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test`
- Commit messages: repo style + `(AI-assisted: Cursor/GLM)`. In PowerShell use `;` between
  git commands (not `&&`).

## Context from Tasks 1–3 (already merged)

- `SecurityConfig` (`com.paylink.config`) exists: STATELESS, `anyRequest().permitAll()`,
  implements `WebMvcConfigurer` so `@WebMvcTest` slices scan it.
- `JwtService` (`com.paylink.account`): `encode(UUID, Role, VerificationLevel)`,
  `SecretKey key()`, `static final String ISSUER = "paylink"`.
- `AuthService.login()` returns `LoginResult(String token, User user)`.
- `WalletController` still authenticates via `@RequestHeader("X-Auth-Token") UUID token` +
  `SessionStore sessions` + private `requireUserId(...)`.
- `ApiExceptionHandler` has an `InvalidSessionException` handler to remove.
- Current suite: 24 tests, green.

## Steps

**Step 1: Extend `SecurityConfig`** — add the decoder bean and resource-server wiring.
IMPORTANT: build the decoder from the `jwt.secret` property directly — do NOT inject
`JwtService` here: `@WebMvcTest` slices load `SecurityConfig` (WebMvcConfigurer trick) but
not `@Service` beans, so a `JwtService` dependency would break the slice context.

```java
  @Bean
  JwtDecoder jwtDecoder(@Value("${jwt.secret}") String base64Secret) {
    byte[] secret = java.util.Base64.getDecoder().decode(base64Secret);
    javax.crypto.SecretKey key = new javax.crypto.spec.SecretKeySpec(secret, "HmacSHA256");
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(JwtService.ISSUER));
    return decoder;
  }
```

and in the chain, after `sessionManagement(...)`:

```java
        .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
```

(imports to add: `org.springframework.beans.factory.annotation.Value`,
`org.springframework.security.oauth2.jwt.JwtDecoder`, `org.springframework.security.oauth2.jwt.NimbusJwtDecoder`,
`org.springframework.security.oauth2.jwt.JwtValidators`,
`org.springframework.security.config.Customizer`, and `com.paylink.account.JwtService`
is referenced only statically for `ISSUER` — no bean dependency).

**Step 2: `WalletController` reads the principal, not a header**

Replace both endpoint signatures; delete `requireUserId`, the `SessionStore` field and its
import; add these imports:

```java
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
```

New bodies:

```java
  @GetMapping("/balance")
  public BalanceResponse balance(@AuthenticationPrincipal Jwt principal) {
    Wallet wallet = walletService.walletOfUser(userIdFrom(principal));
    return new BalanceResponse(
        walletService.getAvailableBalance(wallet.getId()),
        walletService.getHeldBalance(wallet.getId()),
        wallet.getCurrency());
  }

  @PostMapping("/topup")
  @ResponseStatus(HttpStatus.CREATED)
  public TopUpResponse topUp(
      @AuthenticationPrincipal Jwt principal, @RequestBody TopUpRequest request) {
    Wallet wallet = walletService.walletOfUser(userIdFrom(principal));
    LedgerEntry entry = walletService.topUp(wallet.getId(), request.amount(), request.source());
    return new TopUpResponse(
        entry.getReferenceCode(),
        entry.getAmount(),
        walletService.getAvailableBalance(wallet.getId()));
  }

  private UUID userIdFrom(Jwt principal) {
    return UUID.fromString(principal.getSubject());
  }
```

**Step 3: Delete the placeholder classes and their handler entry**

```powershell
git rm src/main/java/com/paylink/account/SessionStore.java src/main/java/com/paylink/wallet/InvalidSessionException.java
```

In `src/main/java/com/paylink/api/ApiExceptionHandler.java`: remove the
`InvalidSessionException` handler method and its import.

**Step 4: Rewrite `src/test/java/com/paylink/wallet/WalletControllerTest.java`**

- Remove `@MockitoBean private SessionStore sessions;` and its import.
- Add static import:
  `import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;`
- Every authenticated request gains `.with(jwt().jwt(j -> j.subject(userId.toString())))`.
- Replace the `unknownTokenIsUnauthorized` test with:

```java
  @Test
  void noTokenIsUnauthorized() throws Exception {
    mvc.perform(get("/wallet/balance")).andExpect(status().isUnauthorized());
  }
```

Full target file (verbatim):

```java
package com.paylink.wallet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paylink.account.User;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** API contract tests of the wallet endpoints (FR-3, FR-4). */
@WebMvcTest(WalletController.class)
class WalletControllerTest {

  @Autowired
  private MockMvc mvc;

  @MockitoBean
  private WalletService walletService;

  private UUID userId;
  private UUID walletId;

  @BeforeEach
  void setUp() {
    userId = UUID.randomUUID();
    walletId = UUID.randomUUID();
  }

  private Wallet walletFor(UUID ownerUserId) {
    User owner = new User();
    owner.setId(ownerUserId);
    Wallet wallet = new Wallet();
    wallet.setId(walletId);
    wallet.setUser(owner);
    wallet.setCurrency("EGP");
    wallet.setStatus(WalletStatus.ACTIVE);
    return wallet;
  }

  @Test
  void balanceReturnsAvailableAndHeldSeparately() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));
    when(walletService.getAvailableBalance(walletId)).thenReturn(new BigDecimal("647.50"));
    when(walletService.getHeldBalance(walletId)).thenReturn(new BigDecimal("352.50"));

    mvc.perform(get("/wallet/balance").with(jwt().jwt(j -> j.subject(userId.toString()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(647.50))
        .andExpect(jsonPath("$.held").value(352.50))
        .andExpect(jsonPath("$.currency").value("EGP"));
  }

  @Test
  void noTokenIsUnauthorized() throws Exception {
    mvc.perform(get("/wallet/balance")).andExpect(status().isUnauthorized());
  }

  @Test
  void topUpReturnsReferenceAndNewBalance() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));
    Wallet wallet = walletFor(userId);
    LedgerEntry entry = new LedgerEntry();
    entry.setWallet(wallet);
    entry.setEntryType(LedgerEntryType.TOP_UP);
    entry.setBalanceBucket(BalanceBucket.AVAILABLE);
    entry.setDirection(EntryDirection.CREDIT);
    entry.setAmount(new BigDecimal("500.00"));
    entry.setCurrency("EGP");
    entry.setReferenceCode("LE-123");
    when(walletService.topUp(any(), any(), any())).thenReturn(entry);
    when(walletService.getAvailableBalance(walletId)).thenReturn(new BigDecimal("500.00"));

    mvc.perform(
            post("/wallet/topup")
                .with(jwt().jwt(j -> j.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 500.00, \"source\": \"simulated card\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.referenceCode").value("LE-123"))
        .andExpect(jsonPath("$.amount").value(500.00))
        .andExpect(jsonPath("$.newBalance").value(500.00));
  }

  @Test
  void topUpWithNonPositiveAmountIsRejected() throws Exception {
    when(walletService.walletOfUser(userId)).thenReturn(walletFor(userId));
    when(walletService.topUp(any(), any(), any()))
        .thenThrow(new IllegalArgumentException("Amount must be positive, got 0"));

    mvc.perform(
            post("/wallet/topup")
                .with(jwt().jwt(j -> j.subject(userId.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": 0, \"source\": \"card\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").isNotEmpty());
  }
}
```

**Step 5: Run the suite**

Run: `& $mvn test`
Expected: 24 tests, BUILD SUCCESS

**Step 6: Commit**

```powershell
git add -A; git commit -m "feat: stateless JWT validation via resource server; Bearer header; delete SessionStore (AI-assisted: Cursor/GLM)"
```
