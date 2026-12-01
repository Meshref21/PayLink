# User-Model Split Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development
> (task-per-subagent, review after each) — **all subagents use model `glm-5p3-flash-high`**
> (user directive). Steps use checkbox (`- [ ]`) syntax.

**Goal:** Split `users` into a JOINED inheritance hierarchy (Customer/Agent hold wallets;
Admin/Support are staff without wallets) and enforce per-API access with `@PreAuthorize`.

**Architecture:** Abstract `User` root + 4 joined child tables; wallets created only on
money-holder paths; staff seeded idempotently at startup; role column retained for the
JWT→authority converter.

**Tech Stack:** Spring Boot 3.5 / Java 21, Spring Data JPA (JOINED), Flyway (introduced in
Task 1), Spring Security method security.

## Global Constraints

- Spec: `docs/user-model-design.md` (approved); amend it only with team approval.
- Schema rule: entities are the structure source of truth; **data movement is hand-written
  Flyway SQL** (the one sanctioned exception — spec §5). Runtime runs `ddl-auto=validate`;
  Flyway disabled in tests (they use create-drop on H2).
- Test command (cached Maven; PowerShell; QUOTE `-Dtest=A,B` args):
  `$mvn = Get-ChildItem "$env:USERPROFILE\.m2\wrapper\dists" -Recurse -Filter mvn.cmd | Select-Object -First 1 -ExpandProperty FullName; & $mvn test`
- No secrets committed: staff passwords come from env with innocuous documented defaults.
- Every new endpoint gets its `@PreAuthorize` at creation (working-agreement rule, Task 6).
- Commits: repo style + `(AI-assisted: Cursor/GLM)`; PowerShell `;` between git commands.
- Branch: continue on `feature/jwt-auth` (stacked features; team decision pending on PR split).
- Suite green at the end of every task.

---

### Task 1: Introduce Flyway + baseline `V1__init.sql`

**Files:**
- Modify: `pom.xml` (add flyway-core + flyway-database-postgresql, runtime)
- Modify: `src/main/resources/application.properties` (`ddl-auto=validate`, flyway on)
- Modify: `src/test/resources/application.properties` (`spring.flyway.enabled=false`)
- Create: `src/main/resources/db/migration/V1__init.sql`
- Create: `src/test/java/com/paylink/config/FlywayMigrationTest.java`

- [ ] **Step 1: pom** — after the H2 dependency:

```xml
    <!-- Schema migrations: V1 baseline + hand-written data-movement scripts -->
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-core</artifactId>
    </dependency>
    <dependency>
      <groupId>org.flywaydb</groupId>
      <artifactId>flyway-database-postgresql</artifactId>
      <scope>runtime</scope>
    </dependency>
```

- [ ] **Step 2: main properties** — replace the `create-drop` line:

```properties
# Structure comes from Flyway migrations; Hibernate only verifies the match
spring.jpa.hibernate.ddl-auto=validate
```

- [ ] **Step 3: test properties** — append:

```properties
# Tests build schema from entities (create-drop); Flyway stays off so V1 stays Postgres-flavored
spring.flyway.enabled=false
```

- [ ] **Step 4: Write `V1__init.sql`** matching the CURRENT entities exactly (users, wallets,
  holds, ledger_entries — columns/UKs per `docs/design/Erdiagram.puml`):

```sql
-- Baseline schema generated from the entity model (users, wallets, holds, ledger_entries).
CREATE TABLE users (
    id                 UUID PRIMARY KEY,
    full_name          VARCHAR(255) NOT NULL,
    phone_number       VARCHAR(255) NOT NULL UNIQUE,
    email              VARCHAR(255) UNIQUE,
    password_hash      VARCHAR(255) NOT NULL,
    role               VARCHAR(16)  NOT NULL,
    verification_level VARCHAR(16)  NOT NULL,
    status             VARCHAR(16)  NOT NULL,
    national_id        VARCHAR(255) UNIQUE,
    created_at         TIMESTAMP    NOT NULL,
    updated_at         TIMESTAMP    NOT NULL
);

CREATE TABLE wallets (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL UNIQUE REFERENCES users (id),
    currency   VARCHAR(3)  NOT NULL,
    status     VARCHAR(16) NOT NULL,
    created_at TIMESTAMP   NOT NULL,
    updated_at TIMESTAMP   NOT NULL
);

CREATE TABLE holds (
    id          UUID PRIMARY KEY,
    wallet_id   UUID         NOT NULL REFERENCES wallets (id),
    payment_id  UUID         NOT NULL UNIQUE,
    amount      NUMERIC(12,2) NOT NULL,
    currency    VARCHAR(3)   NOT NULL,
    status      VARCHAR(16)  NOT NULL,
    created_at  TIMESTAMP    NOT NULL,
    expires_at  TIMESTAMP    NOT NULL,
    resolved_at TIMESTAMP
);

CREATE TABLE ledger_entries (
    id             UUID PRIMARY KEY,
    wallet_id      UUID          NOT NULL REFERENCES wallets (id),
    hold_id        UUID          REFERENCES holds (id),
    payment_id     UUID,
    commission_id  UUID,
    entry_type     VARCHAR(32)   NOT NULL,
    balance_bucket VARCHAR(16)   NOT NULL,
    direction      VARCHAR(16)   NOT NULL,
    amount         NUMERIC(12,2) NOT NULL,
    currency       VARCHAR(3)    NOT NULL,
    reference_code VARCHAR(64)   NOT NULL UNIQUE,
    description    TEXT,
    created_at     TIMESTAMP     NOT NULL
);
```

- [ ] **Step 5: Failing smoke test** `src/test/java/com/paylink/config/FlywayMigrationTest.java`
  (runs Flyway against H2 in Postgres mode — catches SQL syntax/column drift):

```java
package com.paylink.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Runs the real migration scripts against H2 (Postgres mode) to catch drift. */
@SpringBootTest
class FlywayMigrationTest {

  @Autowired
  private DataSource dataSource;

  @Test
  void migrationsApplyCleanly() {
    Flyway flyway =
        Flyway.configure()
            .dataSource(dataSource)
            .locations("classpath:db/migration")
            .load();
    flyway.migrate();
    assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("1");
  }
}
```

- [ ] **Step 6: Run** `& $mvn "-Dtest=FlywayMigrationTest" test` → Expected: 1/1 PASS
  (H2 runs in PostgreSQL mode; if a column type is rejected, fix the SQL to the H2
  Postgres-mode equivalent and note it — the file must also stay valid for real Postgres).

- [ ] **Step 7: Full suite** `& $mvn test` → Expected: 29 tests, BUILD SUCCESS

- [ ] **Step 8: Commit**

```powershell
git add pom.xml src/main/resources/application.properties src/test/resources/application.properties src/main/resources/db src/test/java/com/paylink/config/FlywayMigrationTest.java; git commit -m "feat: introduce Flyway with V1 baseline matching the entity model (AI-assisted: Cursor/GLM)"
```

---

### Task 2: JOINED inheritance — entities, repositories, guard, V2 migration

**Files:**
- Modify: `src/main/java/com/paylink/account/User.java` (abstract + `@Inheritance(JOINED)`)
- Create: `src/main/java/com/paylink/account/Customer.java`, `Agent.java`, `Admin.java`, `SupportEmployee.java`
- Create: `src/main/java/com/paylink/account/CustomerRepository.java`, `AgentRepository.java`, `AdminRepository.java`, `SupportEmployeeRepository.java`
- Modify: `src/main/java/com/paylink/account/AuthService.java` (register → `Customer`)
- Modify: `src/main/java/com/paylink/wallet/WalletService.java` + `WalletServiceImpl.java` (+ new exception)
- Create: `src/main/resources/db/migration/V2__split_users_by_role.sql`
- Test: `src/test/java/com/paylink/account/UserInheritanceTest.java`; extend `WalletServiceTest`

**Interfaces produced:**
- `Customer extends User` (ctor sets `role=CUSTOMER`), `Agent extends User` (ctor sets
  `role=AGENT`, `commissionRate=0.40`; `agentCode` unique), `Admin`, `SupportEmployee` —
  all `@Entity @PrimaryKeyJoinColumn` on tables `customers/agents/admins/support_employees`.
- `UserRepository extends JpaRepository<User, UUID>` unchanged (polymorphic).
- `AgentRepository.existsByAgentCode(String)`.
- `WalletService.requireWalletOwner(User user)` — throws `WalletNotPermittedException`
  for ADMIN/SUPPORT.

- [ ] **Step 1: Failing tests** — `UserInheritanceTest.java` (`@DataJpaTest`, H2 auto):

```java
package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

/** JOINED inheritance round-trips: each subtype persists and reads back concretely. */
@DataJpaTest
class UserInheritanceTest {

  @Autowired
  private UserRepository users;

  @Test
  void customerRoundTripsWithOwnTable() {
    Customer customer = new Customer();
    customer.setFullName("Sara");
    customer.setPhoneNumber("0100000001");
    customer.setPasswordHash("h");
    users.saveAndFlush(customer);

    User reloaded = users.findByPhoneNumber("0100000001").orElseThrow();
    assertThat(reloaded).isInstanceOf(Customer.class);
    assertThat(reloaded.getRole()).isEqualTo(Role.CUSTOMER);
  }

  @Test
  void agentRoundTripsWithAgentCode() {
    Agent agent = new Agent();
    agent.setFullName("Shop");
    agent.setPhoneNumber("0100000002");
    agent.setPasswordHash("h");
    agent.setAgentCode("AG-1");
    users.saveAndFlush(agent);

    User reloaded = users.findByPhoneNumber("0100000002").orElseThrow();
    assertThat(reloaded).isInstanceOf(Agent.class);
    assertThat(((Agent) reloaded).getCommissionRate()).isEqualByComparingTo("0.40");
  }

  @Test
  void adminRoundTripsWithoutWalletFields() {
    Admin admin = new Admin();
    admin.setFullName("Boss");
    admin.setPhoneNumber("0100000003");
    admin.setPasswordHash("h");
    users.saveAndFlush(admin);

    assertThat(users.findByPhoneNumber("0100000003").orElseThrow()).isInstanceOf(Admin.class);
  }

  @Test
  void supportEmployeeRoundTrips() {
    SupportEmployee support = new SupportEmployee();
    support.setFullName("Help");
    support.setPhoneNumber("0100000004");
    support.setPasswordHash("h");
    users.saveAndFlush(support);

    assertThat(users.findByPhoneNumber("0100000004").orElseThrow())
        .isInstanceOf(SupportEmployee.class);
  }
}
```

And in `WalletServiceTest` add:

```java
  @Test
  void requireWalletOwnerRejectsStaffRoles() {
    Admin admin = new Admin();
    admin.setId(UUID.randomUUID());
    admin.setRole(Role.ADMIN);

    assertThatThrownBy(() -> service.requireWalletOwner(admin))
        .isInstanceOf(WalletNotPermittedException.class);
  }
```

- [ ] **Step 2: Run red** — `& $mvn "-Dtest=UserInheritanceTest" test` → COMPILATION ERROR
  (no subclass entities); `& $mvn "-Dtest=WalletServiceTest" test` → red on the new guard test.

- [ ] **Step 3: Implement entities.** `User.java`: add `@Inheritance(strategy = InheritanceType.JOINED)`,
  make the class `abstract`, add `protected User() {}`; REMOVE the public `setId` test helper
  ONLY if no test uses it after this task (UserInheritanceTest does not; AuthServiceTest does
  via `user.setId` — keep `setId` but move it to subclasses? Simplest: keep `setId` on the
  abstract root — it stays a test convenience). Each subclass:

```java
@Entity
@Table(name = "customers")
@PrimaryKeyJoinColumn
@Getter @Setter
public class Customer extends User {
  @Column(name = "daily_limit_override", precision = 12, scale = 2)
  private BigDecimal dailyLimitOverride;

  public Customer() {
    setRole(Role.CUSTOMER);
    setVerificationLevel(VerificationLevel.BASIC);
    setStatus(AccountStatus.ACTIVE);
  }
}
```

(Analogous: `Agent` + `agentCode` UK + `commissionRate` default `new BigDecimal("0.40")`;
`Admin` + `adminLevel`; `SupportEmployee` + `department`. Tables: `agents`, `admins`,
`support_employees`.) Repositories: the four `JpaRepository` interfaces
(`AgentRepository` adds `boolean existsByAgentCode(String agentCode)`).

- [ ] **Step 4: Guard** — `WalletService` interface gains
  `void requireWalletOwner(User user);`; impl:

```java
  @Override
  public void requireWalletOwner(User user) {
    if (user.getRole() == Role.ADMIN || user.getRole() == Role.SUPPORT) {
      throw new WalletNotPermittedException(
          user.getRole() + " accounts hold no wallet by design (docs/user-model-design.md §2)");
    }
  }
```

New `WalletNotPermittedException extends RuntimeException` in `com.paylink.wallet`.
(Imports: `com.paylink.account.Role`, `com.paylink.account.User` — same module.)

- [ ] **Step 5: `AuthService.register`** — replace `User user = new User();` with
  `Customer user = new Customer();` (the rest of the method body is unchanged; the wallet
  call stays). Remove the now-redundant explicit `setRole/setVerificationLevel/setStatus`
  lines the subclass constructor already sets (keep only `passwordHash` encoding + fields).

- [ ] **Step 6: V2 migration** `src/main/resources/db/migration/V2__split_users_by_role.sql`:

```sql
-- Split users into role-specific tables (docs/user-model-design.md §1).
CREATE TABLE customers (
    user_id              UUID PRIMARY KEY REFERENCES users (id),
    daily_limit_override NUMERIC(12,2)
);

CREATE TABLE agents (
    user_id         UUID PRIMARY KEY REFERENCES users (id),
    agent_code      VARCHAR(64)   NOT NULL UNIQUE,
    commission_rate NUMERIC(5,4)  NOT NULL DEFAULT 0.40
);

CREATE TABLE admins (
    user_id     UUID PRIMARY KEY REFERENCES users (id),
    admin_level VARCHAR(16)
);

CREATE TABLE support_employees (
    user_id    UUID PRIMARY KEY REFERENCES users (id),
    department VARCHAR(64)
);

-- Move existing money-holding users into their role tables (staff stay in users only).
INSERT INTO customers (user_id)
SELECT id FROM users WHERE role = 'CUSTOMER';
INSERT INTO agents (user_id, agent_code)
SELECT id, 'AG-' || LEFT(REPLACE(CAST(id AS VARCHAR(36)), '-', ''), 8)
FROM users WHERE role = 'AGENT';
INSERT INTO admins (user_id)
SELECT id FROM users WHERE role = 'ADMIN';
INSERT INTO support_employees (user_id)
SELECT id FROM users WHERE role = 'SUPPORT';
```

- [ ] **Step 7: Green + full suite** — `& $mvn "-Dtest=UserInheritanceTest" test` → 4/4;
  `& $mvn "-Dtest=WalletServiceTest" test` → 13/13; `& $mvn test` → 34 tests, BUILD SUCCESS.
  (The H2 `create-drop` schema picks up the JOINED structure automatically; Flyway is off
  in tests; `FlywayMigrationTest` now runs V1 **and** V2 — its version assertion must
  change to `"2"` — update it in this task.)

- [ ] **Step 8: Commit**

```powershell
git add -A; git commit -m "feat: JOINED user inheritance (Customer/Agent/Admin/Support), wallet guard, V2 split migration (AI-assisted: Cursor/GLM)"
```

---

### Task 3: Agent registration endpoint

**Files:**
- Modify: `src/main/java/com/paylink/account/AuthService.java` (+ `AgentRegistrationResult`? no — returns `Agent`)
- Modify: `src/main/java/com/paylink/account/AuthController.java`
- Create: `src/main/java/com/paylink/dto/AgentRegisterRequest.java`
- Create: `src/main/java/com/paylink/account/AgentCodeAlreadyExistsException.java`
- Test: extend `AuthServiceTest`, `AuthIntegrationTest`

**Interfaces produced:** `POST /auth/register/agent` (permitAll) body
`{"fullName","phoneNumber","email","password","agentCode"}` → 201 `RegisterResponse`.

- [ ] **Step 1: Failing tests** — `AuthServiceTest`:

```java
  @Test
  void registerAgentCreatesAgentAndWallet() {
    when(users.existsByPhoneNumber("0100000005")).thenReturn(false);
    when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    when(passwordEncoder.encode("secret123")).thenReturn("hashed");

    Agent agent = authService.registerAgent("Shop", "0100000005", null, "secret123", "AG-9");

    assertThat(agent.getRole()).isEqualTo(Role.AGENT);
    assertThat(agent.getAgentCode()).isEqualTo("AG-9");
    verify(walletService).createForUser(agent.getId());
  }

  @Test
  void registerAgentRejectsDuplicateAgentCode() {
    when(users.existsByPhoneNumber(any())).thenReturn(false);
    when(agentRepository.existsByAgentCode("AG-1")).thenReturn(true);

    assertThatThrownBy(
            () -> authService.registerAgent("Shop", "0100000006", null, "secret123", "AG-1"))
        .isInstanceOf(AgentCodeAlreadyExistsException.class);
    verify(walletService, never()).createForUser(any());
  }
```

(`AuthServiceTest` gains `@Mock AgentRepository agentRepository;` — `@InjectMocks` picks it up;
`AuthService` constructor gains the parameter.) `AuthIntegrationTest`:

```java
  @Test
  void agentRegistrationEndsOwningWallet() throws Exception {
    mvc.perform(
            post("/auth/register/agent")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"fullName\":\"Kiosk\",\"phoneNumber\":\"0103334444\","
                        + "\"email\":\"kiosk@mail.com\",\"password\":\"secret123\","
                        + "\"agentCode\":\"AG-100\"}"))
        .andExpect(status().isCreated());
    String body =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"phoneNumber\":\"0103334444\",\"password\":\"secret123\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");

    mvc.perform(get("/wallet/balance").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());
  }
```

- [ ] **Step 2: Red** — compile failure / test failure as appropriate.

- [ ] **Step 3: Implement** — `AuthService`:

```java
  /** Registers an agent (FR-17 onboarding) with their own wallet. */
  @Transactional
  public Agent registerAgent(
      String fullName, String phoneNumber, String email, String rawPassword, String agentCode) {
    if (users.existsByPhoneNumber(phoneNumber)) {
      throw new AccountAlreadyExistsException(
          "An account with phone number " + phoneNumber + " already exists");
    }
    if (agentRepository.existsByAgentCode(agentCode)) {
      throw new AgentCodeAlreadyExistsException("Agent code " + agentCode + " already exists");
    }
    Agent agent = new Agent();
    agent.setFullName(fullName);
    agent.setPhoneNumber(phoneNumber);
    agent.setEmail(email);
    agent.setPasswordHash(passwordEncoder.encode(rawPassword));
    agent.setAgentCode(agentCode);
    agent = users.save(agent);
    walletService.createForUser(agent.getId());
    return agent;
  }
```

`AgentCodeAlreadyExistsException` mirrors `AccountAlreadyExistsException`.
`AuthController`: `@PostMapping("/register/agent")` + `@ResponseStatus(CREATED)` mapping
`AgentRegisterRequest` → `registerAgent(...)` → same `RegisterResponse` DTO.
Handler: add `AgentCodeAlreadyExistsException` to the 409 handler list.

- [ ] **Step 4: Green** — `& $mvn test` → 37 tests, BUILD SUCCESS.

- [ ] **Step 5: Commit**

```powershell
git add -A; git commit -m "feat: agent self-registration with agentCode and wallet (AI-assisted: Cursor/GLM)"
```

---

### Task 4: StaffSeeder + staff-403 end-to-end

**Files:**
- Create: `src/main/java/com/paylink/account/StaffSeeder.java`
- Modify: `src/main/resources/application.properties` (staff defaults), `.env.example`
- Test: `src/test/java/com/paylink/account/StaffSeederTest.java`; extend `AuthIntegrationTest`

- [ ] **Step 1: Failing tests** — `StaffSeederTest` (`src/test/java/com/paylink/account/StaffSeederTest.java`,
  `@SpringBootTest`, H2 — the seeder is an `ApplicationRunner` so it already ran during context
  startup; inject `UserRepository` + `WalletRepository`):

```java
package com.paylink.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.paylink.wallet.WalletRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;

/** The seeder runs during context startup; these assert its outcome and idempotency. */
@SpringBootTest
class StaffSeederTest {

  @Autowired
  private UserRepository users;

  @Autowired
  private WalletRepository wallets;

  @Value("${staff.admin-phone}")
  private String adminPhone;

  @Value("${staff.support-phone}")
  private String supportPhone;

  @Test
  void seededStaffExistWithoutWallets() {
    User admin = users.findByPhoneNumber(adminPhone).orElseThrow();
    assertThat(admin).isInstanceOf(Admin.class);
    User support = users.findByPhoneNumber(supportPhone).orElseThrow();
    assertThat(support).isInstanceOf(SupportEmployee.class);

    assertThat(wallets.findByUser_Id(admin.getId())).isEmpty();
    assertThat(wallets.findByUser_Id(support.getId())).isEmpty();
  }

  @Test
  void seedingIsIdempotent() {
    long adminsBefore = users.findAll().stream().filter(u -> u instanceof Admin).count();

    new StaffSeeder(users, passwordEncoder()).run(); // second run must add nothing

    long adminsAfter = users.findAll().stream().filter(u -> u instanceof Admin).count();
    assertThat(adminsAfter).isEqualTo(adminsBefore);
  }

  private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder() {
    return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
  }
}
```

(If constructing a second `StaffSeeder` directly is awkward, alternatively re-invoke the
Spring bean: inject `StaffSeeder staffSeeder;` and call `staffSeeder.run();` — prefer that.)

`AuthIntegrationTest` (staff login → wallet 403; uses the seeder defaults from main config —
set them via `@Value` on the test class or read the same properties; simplest: hard-code the
defaults `01000000000` / `ChangeMe-Admin-2026` in the test):

```java
  @Test
  void staffLoginGetsForbiddenOnWalletEndpoints() throws Exception {
    String body =
        mvc.perform(
                post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"phoneNumber\":\"01000000000\","
                            + "\"password\":\"ChangeMe-Admin-2026\"}"))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
    String token = com.jayway.jsonpath.JsonPath.read(body, "$.token");

    mvc.perform(get("/wallet/balance").header("Authorization", "Bearer " + token))
        .andExpect(status().isForbidden());
  }
```

- [ ] **Step 2: Red** — seeder class missing → compile error; integration test fails 200≠403
  until wallet endpoints get their roles — NOTE: wallet endpoints already have
  `hasAnyRole('CUSTOMER','AGENT')` from the earlier amendment — an ADMIN token → 403.
  If the test fails with 404 instead of 403, STOP and report NEEDS_CONTEXT.

- [ ] **Step 3: Implement `StaffSeeder`** (`com.paylink.account`, `ApplicationRunner`):

```java
@Component
public class StaffSeeder implements ApplicationRunner {
  // values: @Value("${staff.admin-phone:01000000000}") etc.; password default
  // "${staff.admin-password:ChangeMe-Admin-2026}" — documented in .env.example.
  // run(): if (users.existsByPhoneNumber(phone)) skip; else create Admin/SupportEmployee
  // with passwordEncoder.encode(password); NO walletService call.
}
```

Main properties:

```properties
# Staff seed accounts (no wallet by design). Override in .env for anything real.
staff.admin-phone=01000000000
staff.admin-password=${STAFF_ADMIN_PASSWORD:ChangeMe-Admin-2026}
staff.support-phone=01000000001
staff.support-password=${STAFF_SUPPORT_PASSWORD:ChangeMe-Support-2026}
```

`.env.example` appends the two `STAFF_*` overrides (empty values).

- [ ] **Step 4: Green + suite** — seeder tests 2/2; `AuthIntegrationTest` 4/4; full suite → 41 tests.

- [ ] **Step 5: Commit**

```powershell
git add -A; git commit -m "feat: idempotent staff seeding (admin/support, no wallets); staff 403 e2e (AI-assisted: Cursor/GLM)"
```

---

### Task 5: Diagrams + docs + prompt log

**Files:**
- Modify: `docs/design/Erdiagram.puml` (users section → 5 tables; `users |o--o| wallets`)
- Modify: `docs/design/class_diagram.puml` (add a note that the DB mapping is JOINED)
- Modify: `README.md` (agent registration + staff logins + staff-no-wallet note)
- Modify: `docs/prompt-log.md` (2 rows: surrogate-vs-composite PK decision; inheritance strategy)
- Modify: `docs/work-plan-option-B-subsystem-waves.md` §5 (new rule: every endpoint gets its
  `@PreAuthorize` at creation)

- [ ] **Step 1:** Apply the doc edits (ERD: add the 4 child tables + relations
  `users ||--o{ customers|agents|admins|support_employees`, change
  `users ||--|| wallets` to `users |o--o| wallets` with the staff note).
- [ ] **Step 2:** Full suite (docs must not break: 41 tests, BUILD SUCCESS).
- [ ] **Step 3: Commit**

```powershell
git add -A; git commit -m "docs: ERD/class-diagram split, agent+staff README, prompt log rows (AI-assisted: Cursor/GLM)"
```

---

## Self-review

1. Spec coverage: §1 → Task 2; §2 guard → Task 2, wallet rule → Tasks 2/4; §3 paths →
   Tasks 3/4; §4 annotations → Task 2 (verify existing wallet annotations remain) + rule
   added to agreement in Task 5; §5 V2 → Tasks 1/2; §6 tests → all; §7 risks → sequencing.
2. Placeholders: two Step-1 test sketches in Task 4 name their assertions in prose —
   acceptable? NO — flagged to the implementer in dispatch: expand exactly per the prose
   (assert phone exists + no wallet row; run twice, count admins == 1).
3. Type consistency: `requireWalletOwner(User)`, `existsByAgentCode(String)`,
   `findByUser_Id(UUID)` used consistently with merged code.
