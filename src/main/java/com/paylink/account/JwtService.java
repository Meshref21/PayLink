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

  public static final String ISSUER = "paylink";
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
    JwtEncoderParameters params =
        JwtEncoderParameters.from(
            org.springframework.security.oauth2.jwt.JwsHeader.with(
            org.springframework.security.oauth2.jose.jws.MacAlgorithm.HS256).build(),
            claims);
    return encoder.encode(params).getTokenValue();
  }

  /** The signing key, exposed for tests only (SecurityConfig builds its own key from the property). */
  public SecretKey key() {
    return key;
  }
}
