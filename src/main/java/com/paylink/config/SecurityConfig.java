package com.paylink.config;

import com.paylink.account.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Security filter chain: stateless resource-server validation of HS256 JWTs sent as
 * {@code Authorization: Bearer} tokens. {@code POST /auth/register},
 * {@code POST /auth/register/agent}, {@code POST /auth/login},
 * {@code POST /api/callbacks/topupnet} and {@code GET /actuator/health} are {@code permitAll};
 * everything else requires a valid JWT.
 *
 * <p>Implements WebMvcConfigurer (all-default methods, no behavior change) so that
 * {@code @WebMvcTest} slices include this class: the slice's component scan only
 * admits MVC-related types, and without it the slice falls back to Spring Boot's
 * auto-configured default chain (HTTP Basic + CSRF), which breaks the existing
 * controller tests. This way the real filter chain is what MockMvc exercises.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig implements WebMvcConfigurer {

  @Bean
  SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth
                    .requestMatchers(
                        org.springframework.http.HttpMethod.POST,
                        "/auth/register",
                        "/auth/register/agent",
                        "/auth/login",
                        "/api/callbacks/topupnet")
                    .permitAll()
                    .requestMatchers(org.springframework.http.HttpMethod.GET, "/actuator/health")
                    .permitAll()
                    .requestMatchers(
                        org.springframework.http.HttpMethod.GET,
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml")
                    .permitAll()
                    .requestMatchers(
                        org.springframework.http.HttpMethod.HEAD,
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml")
                    .permitAll()
                    // The demo web UI (static pages + assets) and the error dispatch
                    // are public; every API call the pages make still needs a JWT.
                    .requestMatchers(
                        org.springframework.http.HttpMethod.GET,
                        "/",
                        "/index.html",
                        "/wallet.html",
                        "/pay.html",
                        "/admin.html",
                        "/admin-report.html",
                        "/admin-verify.html",
                        "/admin-config.html",
                        "/admin-billers.html",
                        "/admin-reconciliation.html",
                        "/support.html",
                        "/electroco.html",
                        "/aquaco.html",
                        "/topupnet.html",
                        "/css/*",
                        "/js/*",
                        "/favicon.ico",
                        "/error")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(
            oauth2 ->
                oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
    return http.build();
  }

  /**
   * Maps the JWT "role" claim to ROLE_<value> authorities — Spring's default
   * converter reads scope/scp only, which our tokens do not carry (design §9).
   */
  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName("role");
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }

  /**
   * Decodes and validates incoming {@code Authorization: Bearer} tokens against the same
   * HS256 secret the encoder uses. Built directly from the {@code jwt.secret} property —
   * deliberately NOT via {@link JwtService}: {@code @WebMvcTest} slices load this config
   * (WebMvcConfigurer marker) but not {@code @Service} beans, so a service dependency here
   * would break the slice context.
   */
  @Bean
  JwtDecoder jwtDecoder(@Value("${jwt.secret}") String base64Secret) {
    byte[] secret = java.util.Base64.getDecoder().decode(base64Secret);
    javax.crypto.SecretKey key = new javax.crypto.spec.SecretKeySpec(secret, "HmacSHA256");
    NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(JwtService.ISSUER));
    return decoder;
  }
}
