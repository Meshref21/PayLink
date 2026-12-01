# Task 1: Security foundation (dependencies + permissive filter chain)

Read this first — it is your requirements, with the exact values to use verbatim.

## Global Constraints (binding)

- ERD unchanged: no new tables/columns.
- Never `@Data` on entities; records for DTOs; DTOs live in `com.paylink.dto` (team convention).
- Secrets never committed: secret lives in `.env` (gitignored), documented in `.env.example`.
- Test command (this machine has no `mvn` on PATH; use the cached Maven):
  `$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test`
- Commit messages follow repo style (`Added:`/`Fixed:`/`test:`/`feat:`) and name the AI tool
  when AI wrote more than half of a change: append `(AI-assisted: Cursor/GLM)`.
- The suite must be green at the end of every task (TDD: red → green → commit).

## Steps

**Step 1: Add the three dependencies to `pom.xml`** (inside `<dependencies>`, after the H2 block):

```xml
    <!-- Security: filter chain + native JWT validation (design: docs/jwt-auth-design.md) -->
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-security</artifactId>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
    </dependency>
    <dependency>
      <groupId>org.springframework.security</groupId>
      <artifactId>spring-security-test</artifactId>
      <scope>test</scope>
    </dependency>
```

**Step 2: Create the permissive transitional config** `src/main/java/com/paylink/config/SecurityConfig.java`
(keeps the current suite green; Task 5 locks it down later):

```java
package com.paylink.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security filter chain. TRANSITIONAL STATE: everything is permitAll until Task 5
 * wires the JWT decoder and locks the routes down.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  @Bean
  SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
    return http.build();
  }
}
```

**Step 3: Run the suite**

Run: the `$mvn` command from Global Constraints.
Expected: `Tests run: 22 ... BUILD SUCCESS`

**Step 4: Commit**

```bash
git add pom.xml src/main/java/com/paylink/config/SecurityConfig.java
git commit -m "Added: Spring Security deps and stateless filter chain (transitional permitAll) (AI-assisted: Cursor/GLM)"
```
