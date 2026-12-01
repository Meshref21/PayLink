package com.paylink.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Security filter chain. TRANSITIONAL STATE: everything is permitAll until Task 5
 * wires the JWT decoder and locks the routes down.
 *
 * <p>Implements WebMvcConfigurer (all-default methods, no behavior change) so that
 * {@code @WebMvcTest} slices include this class: the slice's component scan only
 * admits MVC-related types, and without it the slice falls back to Spring Boot's
 * auto-configured default chain (HTTP Basic + CSRF), which breaks the existing
 * controller tests. This way the real filter chain is what MockMvc exercises.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig implements WebMvcConfigurer {

  @Bean
  SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
    return http.build();
  }
}
