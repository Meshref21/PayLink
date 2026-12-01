# User Model Split — Design (approved 2026-12-01)

Amends the approved user model: users split by role using **JPA JOINED inheritance**;
staff (ADMIN, SUPPORT) have **no account-wallet side** — no wallet row, and every API
declares who may call it via `@PreAuthorize`. Supersedes the single-table `users`
mapping introduced during Wave 1. ERD impact: **yes** — the users section is restructured
(team-approved; diagrams updated in this work).

## 1. Inheritance: JOINED, 4 subclasses

```text
users (id, full_name, phone_number UK, email UK, password_hash,
       role, verification_level, status, created_at, updated_at)
  ├── customers           (user_id PK/FK, daily_limit_override)
  ├── agents              (user_id PK/FK, agent_code UK, commission_rate)
  ├── admins              (user_id PK/FK, admin_level)
  └── support_employees   (user_id PK/FK, department)
```

- `User` becomes `abstract`, annotated `@Entity @Inheritance(JOINED)`
  (`@Inheritance` on an abstract root still applies to the hierarchy).
- Each subclass is an `@Entity` whose PK is also a FK to `users.id` (`@PrimaryKeyJoinColumn`).
- `role` stays a real column on `users` (set in each subclass constructor) — the JWT
  `role` claim and the `ROLE_` authority converter keep working unchanged.
- `Wallet.user` stays `@OneToOne` to the **parent** `User`.
- Rejected alternatives (prompt-log candidates): single-table with nullable role columns
  (current state — couples staff rows to money concerns); table-per-class (no FK integrity
  across the hierarchy).

## 2. Wallet rule

- Wallets exist only for `CUSTOMER` and `AGENT`.
- Creation happens only on the two paths that create money-holding users
  (customer register, agent register) — never in seeding.
- Guard: `WalletService.requireWalletOwner(User user)` throws
  `UnsupportedOperationException`-style domain exception for ADMIN/SUPPORT, so future
  code paths cannot silently wallet a staff account.
- DB-level conditional-absence is not enforced (no trigger) — application layer + tests.
- ERD: `users |o--o| wallets` (zero-or-one on the user side).

## 3. Account-creation paths

| Path | Creates | Wallet |
| :--- | :--- | :--- |
| `POST /auth/register` (public) | `Customer` (BASIC) | yes |
| `POST /auth/register/agent` (public, new) | `Agent` (BASIC) — requires unique `agentCode` | yes |
| `StaffSeeder` (ApplicationRunner, idempotent) | one `Admin` + one `SupportEmployee` | **no** |

Seeder configuration (env-overridable, no secrets committed):
`STAFF_ADMIN_PHONE`, `STAFF_ADMIN_PASSWORD`, `STAFF_SUPPORT_PHONE`, `STAFF_SUPPORT_PASSWORD`
— defaults documented in `.env.example`; seeder skips creation if the phone already exists.

## 4. Per-API authorization (`@PreAuthorize` — every endpoint declares its roles)

| Endpoint | Access |
| :--- | :--- |
| `POST /auth/register` | permitAll (public by design) |
| `POST /auth/register/agent` | permitAll |
| `POST /auth/login` | permitAll |
| `GET /wallet/balance` | `hasAnyRole('CUSTOMER','AGENT')` |
| `POST /wallet/topup` | `hasAnyRole('CUSTOMER','AGENT')` |

Standing rule (added to the plan's working agreement): **every new endpoint gets its
`@PreAuthorize` at creation time** — an endpoint without an explicit access rule is a
review finding. Staff tokens on wallet endpoints → 403 (method security runs before any
wallet lookup).

## 5. Migration

**Superseded (team decision, 2026-12-01):** Flyway migrations were removed from this
branch — schema migrations are implemented by another team member on another branch, so
schema generation here returned to Hibernate (`ddl-auto=update` in the runtime config,
`create-drop` in tests). The JOINED entity structure in §1 is unchanged and is the source
of truth Hibernate generates from; the hand-written V1/V2 scripts and the two Flyway tests
were deleted (commit 3fb18ff). If the migrations branch lands later, its scripts must
produce the same structure §1 describes or runtime `validate` (reintroduced there) will
fail — that cross-check is that branch's responsibility.

## 6. Testing (TDD)

- Repository polymorphism: save each subclass → read back as the correct subtype;
  `role` column consistent with the concrete type.
- Agent registration: creates `Agent` + wallet (e2e via MockMvc).
- StaffSeeder: creates admin + support on first run; idempotent on second; **no wallet rows**.
- Staff login → `403` on `/wallet/balance` (e2e, real token).
- `requireWalletOwner` throws for ADMIN/SUPPORT.

## 7. Risks

- JOINED adds one JOIN per user fetch — accepted at this scale.
- Blast radius: schema + entities + AuthService + seeder + tests in one wave → executed
  as ~5 bite-sized tasks, each green before the next (subagent execution, GLM only).
- Class-diagram note: DB hierarchy now *matches* the drawn inheritance; the ERD and
  class diagram are updated in the same change.
