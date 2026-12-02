package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class JwtServiceTest {

  private static final String BASE64_SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

  private JwtService jwtService;
  private JwtDecoder jwtDecoder;

  @BeforeEach
  void setUp() {
    jwtService = new JwtService(BASE64_SECRET);
    jwtDecoder =
        NimbusJwtDecoder.withSecretKey(jwtService.key())
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
  }

  @Test
  void encodeProducesSignedTokenWithIdentityAndAuthorizationClaims() {
    UUID userId = UUID.randomUUID();
    Instant beforeEncoding = Instant.now();

    String token = jwtService.encode(userId, Role.AGENT, VerificationLevel.VERIFIED);
    Instant afterEncoding = Instant.now();
    Jwt jwt = jwtDecoder.decode(token);
    Object issuerClaim = jwt.getClaims().get("iss");

    assertThat(jwt.getSubject()).isEqualTo(userId.toString());
    assertThat(issuerClaim).isEqualTo(JwtService.ISSUER);
    assertThat(jwt.getClaimAsString("role")).isEqualTo(Role.AGENT.name());
    assertThat(jwt.getClaimAsString("ver")).isEqualTo(VerificationLevel.VERIFIED.name());
    assertThat(jwt.getIssuedAt()).isBetween(beforeEncoding.minusSeconds(1), afterEncoding);
    assertThat(jwt.getExpiresAt())
        .isBetween(
            beforeEncoding.plusSeconds(JwtService.TTL_SECONDS - 1),
            afterEncoding.plusSeconds(JwtService.TTL_SECONDS + 1));
    assertThat(jwt.getExpiresAt()).isAfter(jwt.getIssuedAt());
  }

  @Test
  void decodeRejectsTokenWithModifiedSignature() {
    String token = jwtService.encode(UUID.randomUUID(), Role.CUSTOMER, VerificationLevel.BASIC);
    String[] segments = token.split("\\.");
    char firstSignatureCharacter = segments[2].charAt(0);
    segments[2] = (firstSignatureCharacter == 'A' ? "B" : "A") + segments[2].substring(1);
    String tamperedToken = String.join(".", segments);

    assertThatThrownBy(() -> jwtDecoder.decode(tamperedToken))
        .isInstanceOf(JwtException.class);
  }
}
