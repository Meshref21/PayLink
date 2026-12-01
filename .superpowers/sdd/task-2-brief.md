# Task 2: `JwtService` — issue HS256 tokens (TDD)

Read this first — it is your requirements, with the exact values to use verbatim.

## Global Constraints (binding)

- ERD unchanged: no new tables/columns.
- Never `@Data` on entities; records for DTOs; DTOs live in `com.paylink.dto` (team convention).
- Secrets never committed: secret lives in `.env` (gitignored), documented in `.env.example`.
- Test command (this machine has no `mvn` on PATH; use the cached Maven):
  `$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test`
- Commit messages follow repo style and append `(AI-assisted: Cursor/GLM)`.
- The suite must be green at the end of every task (TDD: red → green → commit).

## Context from Task 1 (already merged)

- `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server` (compile) and
  `spring-security-test` (test) are already in `pom.xml`.
- `src/main/java/com/paylink/config/SecurityConfig.java` exists (transitional permitAll).
- Current suite: 22 tests, green.

## Interfaces

- Produces: `String encode(UUID userId, Role role, VerificationLevel verificationLevel)`
  and `javax.crypto.SecretKey key()` — Task 3 (login) and Task 4 (decoder) consume these.
- `ISSUER` must be a package-visible `static final String` (Task 4's decoder validates it).
- Token design (from the approved spec docs/jwt-auth-design.md): HS256; issuer `paylink`;
  subject = user UUID; claims `role` + `ver` (enum names); expiry = issued + 24 h.

## Steps

**Step 1: Add the test secret to `src/test/resources/application.properties`**

```properties
# Fixed 32-byte Base64 secret so tests are deterministic (dev/prod use JWT_SECRET env var)
jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=
```

**Step 2: Add to `src/main/resources/application.properties`**

```properties
# JWT signing secret (HS256, Base64, >=32 bytes). Set JWT_SECRET in .env / compose.
jwt.secret=${JWT_SECRET:ZGV2LW9ubHktc2VjcmV0LTMyLWJ5dGVzLWNoYW5nZS1tZQ==}
```

**Step 3: Write the failing test** `src/test/java/com/paylink/account/JwtServiceTest.java`:

```java
package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** Round-trip tests of JWT issuing (design §2: HS256, 24h, sub/role/ver claims). */
@SpringBootTest
class JwtServiceTest {

  @Autowired
  private JwtService jwtService;

  private JwtDecoder decoderWith(javax.crypto.SecretKey key) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).build();
    decoder.setJwtValidator(
        org.springframework.security.oauth2.jwt.JwtValidators.createDefaultWithIssuer("paylink"));
    return decoder;
  }

  @Test
  void roundTripPreservesClaimsAndExpiresIn24h() {
    UUID userId = UUID.randomUUID();
    String token = jwtService.encode(userId, Role.CUSTOMER, VerificationLevel.BASIC);

    Jwt jwt = decoderWith(jwtService.key()).decode(token);

    assertThat(jwt.getSubject()).isEqualTo(userId.toString());
    assertThat(jwt.getIssuer().toString()).isEqualTo("paylink");
    assertThat(jwt.getClaim("role")).isEqualTo("CUSTOMER");
    assertThat(jwt.getClaim("ver")).isEqualTo("BASIC");
    assertThat(java.time.Duration.between(Instant.now(), jwt.getExpiresAt()))
        .isGreaterThan(java.time.Duration.ofHours(23));
  }

  @Test
  void tokenSignedWithDifferentSecretIsRejected() {
    String token = jwtService.encode(UUID.randomUUID(), Role.CUSTOMER, VerificationLevel.BASIC);
    byte[] other = "another-secret-with-32-bytes!!".getBytes();
    JwtDecoder wrong = decoderWith(new SecretKeySpec(other, "HmacSHA256"));

    assertThatThrownBy(() -> wrong.decode(token)).isInstanceOf(JwtException.class);
  }
}
```

**Step 4: Run to verify it fails**

Run: `& $mvn -Dtest=JwtServiceTest test`
Expected: COMPILATION ERROR — `cannot find symbol: class JwtService`

**Step 5: Implement `src/main/java/com/paylink/account/JwtService.java`**

```java
package com.paylink.account;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.OctetSequenceKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

/**
 * Issues HS256 JWTs (design §2). Subject = user id; claims carry role and
 * verification level for later role-based rules; DB stays the source of truth.
 */
@Service
public class JwtService {

  static final String ISSUER = "paylink";
  static final long TTL_SECONDS = 24 * 3600;

  private final JwtEncoder encoder;
  private final SecretKey key;

  public JwtService(@Value("${jwt.secret}") String base64Secret) {
    byte[] secret = Base64.getDecoder().decode(base64Secret);
    this.key = new SecretKeySpec(secret, "HmacSHA256");
    JWKSet jwkSet =
        new JWKSet(
            new OctetSequenceKey.Builder(secret)
                .keyUse(KeyUse.SIGNATURE)
                .keyID("paylink-hs256")
                .algorithm(JWSAlgorithm.HS256)
                .build());
    this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(jwkSet));
  }

  /** Encodes a signed JWT for the user; expires in 24 hours. */
  public String encode(UUID userId, Role role, VerificationLevel verificationLevel) {
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(ISSUER)
            .subject(userId.toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(TTL_SECONDS))
            .claim("role", role.name())
            .claim("ver", verificationLevel.name())
            .build();
    return encoder.encode(JwtEncoderParameters.from(claims), JWSAlgorithm.HS256).getTokenValue();
  }

  /** The signing key, exposed for tests and for the decoder bean in SecurityConfig. */
  public SecretKey key() {
    return key;
  }
}
```

**Step 6: Run to verify it passes**

Run: `& $mvn -Dtest=JwtServiceTest test`
Expected: `Tests run: 2, Failures: 0, Errors: 0`

**Step 7: Run the whole suite, then commit**

Run: `& $mvn test` → Expected: 24 tests, BUILD SUCCESS

```bash
git add src/main/java/com/paylink/account/JwtService.java src/test/java/com/paylink/account/JwtServiceTest.java src/main/resources/application.properties src/test/resources/application.properties
git commit -m "feat: JwtService issues HS256 tokens with role/ver claims (AI-assisted: Cursor/GLM)"
```
