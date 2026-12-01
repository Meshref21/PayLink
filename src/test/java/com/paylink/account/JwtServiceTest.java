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
    assertThat(jwt.getClaimAsString("iss")).isEqualTo("paylink");
    assertThat(jwt.getClaimAsString("role")).isEqualTo("CUSTOMER");
    assertThat(jwt.getClaimAsString("ver")).isEqualTo("BASIC");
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

  @Test
  void expiredTokenIsRejected() throws Exception {
    var claims =
        new com.nimbusds.jwt.JWTClaimsSet.Builder()
            .issuer("paylink")
            .subject(UUID.randomUUID().toString())
            .issueTime(java.util.Date.from(Instant.now().minus(java.time.Duration.ofHours(2))))
            .expirationTime(java.util.Date.from(Instant.now().minus(java.time.Duration.ofHours(1))))
            .build();
    var signed =
        new com.nimbusds.jwt.SignedJWT(
            new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.HS256), claims);
    signed.sign(new com.nimbusds.jose.crypto.MACSigner(jwtService.key()));

    assertThatThrownBy(() -> decoderWith(jwtService.key()).decode(signed.serialize()))
        .isInstanceOf(JwtException.class);
  }
}
