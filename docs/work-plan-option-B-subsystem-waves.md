# PayLink — Phase 2 Plan · OPTION B: Subsystem waves, rotating pairs

> One of two candidate plans (see `work-plan.md` for the comparison).
> Model: the team **finishes one subsystem at a time, in dependency order** — two subsystems
> run per wave, each built by a pair. Pairs swap partners every wave.
> Team: Mohamed (M), Rahma (R), Dima (D), Eman (E) · Phase 2 due **Fri 18 Dec** · Midterm **Thu 12 Dec**
> Budget: **10–15 h per person per week**. Waves are sized at ~28 h team-time = **~7 h per
> person per wave → ~14 h per person per week. Fair by construction.**

---

## 1. Pair rotation

| Wave | Pair 1 | Pair 2 |
| :--- | :--- | :--- |
| 1 | M + R | D + E |
| 2 | M + D | R + E |
| 3 | M + E | R + D |
| 4 | M + D | R + E |
| 5 | M + R | D + E |
| 6 | M + E | R + D |

Everyone pairs with everyone exactly twice. **Lead/support rule inside a pair:** whoever
did *not* lead the previous wave leads this one — check the hour ledger at the Friday
review and swap leads next wave if anyone drifts ±3 h.

## 2. The waves (dependency order follows `docs/design/class_diagram.puml`)

### Wave 1 — Foundations (Sat 29 Nov → Wed 3 Dec)

**Order note: entities before schema.** Both pairs write `@Entity` classes straight from
the ERD (test profile uses `ddl-auto=create-drop`, so no migration is needed to run tests).
Pair 1 then freezes the generated DDL into `V1__init.sql`; from then on the rule is
**schema changes only via new Flyway scripts**, and the app runs with `ddl-auto=validate`.

**Pair 1 · Schema, `Money`, Audit, Config — 14 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| Generate DDL from the merged entities (both pairs' `@Entity` classes) and commit it as `V1__init.sql`; hand-add what JPA can't express: unique constraints, indexes, `CHECK (amount > 0)` | 4 | **schema generation** (Hibernate creates SQL from entities — `jakarta.persistence.schema-generation.scripts.action=create`); **`ddl-auto=validate`** (Hibernate *checks* the DB matches the entities instead of changing it) | `docker compose up` migrates a clean DB; app starts with `ddl-auto=validate` |
| `Money` value object: `BigDecimal`-backed, `add/subtract/isGreaterThanOrEqual`; **no float/double for money** (brief §2.7) | 3 | **value object** = immutable type compared by value | unit tests for rounding & comparisons |
| `AuditLog` + a small `AuditRecorder` helper other modules call (who/when/why/action) | 4 | **audit trail** | one test writes + reads an audit row |
| `ConfigurationSetting` table + `ConfigService.get(key)` (fees/limits live in DB, not code — brief §2.6) | 2 | **config table** | test reads a setting |

**Pair 2 · Accounts & Wallet — 14 h · divided: Dima = identity, Eman = wallet/ledger**

**Dima — identity & auth (`users` table) — 7 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| `User`/`Customer`/`Agent`/`Admin`/`SupportEmployee` entity + repository (ERD `users`: `role`, `verification_level`, `status`, unique `phone_number`/`email`/`national_id`, `password_hash`) — **start immediately**, with test profile `ddl-auto=create-drop` (no need to wait for the migration) | 2 | **entity** = class mapped to a table; **repository** = Spring Data interface that does the SQL | save + load in a Testcontainers test |
| `POST /auth/register`: role=CUSTOMER, verification=BASIC, BCrypt hash, duplicate-phone rejection | 3 | **password hashing** (BCrypt — never plain text); **unique constraint** | register works, duplicate phone → clear 400 (FR-1) |
| `POST /auth/login`: verify BCrypt, issue session token; wrong password → 401; all roles use the same login (Phase-1 decision) | 2 | **authentication vs authorization** | login flow tested via API test |

**Eman — wallet & ledger (`wallets`, `ledger_entries`, `holds`) — 7 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| `Wallet`, `LedgerEntry`, `Hold` entities + repositories (ERD: `entry_type`, `balance_bucket` AVAILABLE/HELD, unique `reference_code`) — start immediately with `ddl-auto=create-drop` | 2 | **ledger entry** = immutable row; balance = **sum of entries**, never a stored-and-edited column | repos save + load in a Testcontainers test |
| `WalletService.getBalance()`: sum ledger per `balance_bucket` → available vs held | 2 | **available vs held balance** | test: seeded entries → correct split (FR-5) |
| `POST /wallet/topup` + `WalletService.createForUser()`: one **transaction** = ledger `TOP_UP`/CREDIT row + audit row | 3 | **transaction** (all-or-nothing); **audit trail** (who/when/why — FR-25) | top-up increases available balance; ledger math matches (FR-4) |

**The seam (do together first, ~30 min):** agree the `WalletService` interface.
Dima's `register()` calls `walletService.createForUser(userId)`; until Eman's part merges,
Dima codes against a stub. First finisher picks up the other's leftover tests (the ±3 h
fairness correction). Both depend on Pair 1's `V1__init.sql` + `Money` VO.

### Wave 2 — Catalog, fees, first biller (Wed 3 → Fri 5 Dec)

**Pair 1 · Biller Catalog + Fee strategies — 13 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| Catalog: admin CRUD + customer list with required `InputField`s; seed 4 billers | 6 | **CRUD**, **seed data** | admin adds/disables; disabled hidden from customers (FR-6, FR-7) |
| `FeeStrategy` interface + `FixedFee` (2.50 EGP), `PercentageFee` (1.5%, min 1), `TieredFee` (2/4 EGP) — values from config | 5 | **Strategy pattern** (interface, several implementations picked at runtime — pattern #1) | unit tests per strategy (FR-16) |
| `Promotion` window → fee 0 for one biller between dates | 2 | — | in-window → 0 fee, outside → normal (FR-16.2) |

**Pair 2 · Mock biller framework + ElectroCo — 15 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| `BillerAdapter` / `BillerRequest` / `BillerResponse` interfaces + `BillerAdapterFactory` (per class diagram) | 4 | **adapter** = translator between our clean interface and a biller's messy protocol (pattern #2); **factory** | compiles; orchestrator interface consumes it |
| Mock-biller app with **fault modes**: `healthy / slow / refuse / timeout` (config-driven) | 5 | **mock server** we control so tests are repeatable | runs in compose |
| ElectroCo mock (REST/JSON, fast, instant confirm) + `ElectroCoAdapter` | 6 | **DTO**, **RestClient**, **timeout** (10 s per brief) | inquiry + pay through the adapter works in compose |

**Checkpoint Sun 7 Dec:** demo: register → top-up → inquire ElectroCo bill → see amount+fee+total.

### Wave 3 — Payment core + policies (Sat 6 → Mon 9 Dec)

**Pair 1 · Payment Processing — 16 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| `Payment` + 8 `PaymentState` classes; transitions exactly per brief §2.5, illegal ones rejected + logged | 7 | **state machine**; **State pattern** (each state = own class — pattern #3); **terminal state** (Completed/Rejected/Refunded) | every legal transition works, every illegal one is rejected and logged (FR-11) |
| `PaymentOrchestrator` happy path: limits → inquiry → fee → hold → biller → complete; hold = 2 ledger entries (debit available, credit held) | 5 | **orchestration**; **hold** | pay ElectroCo → Completed; ledger shows hold→charge→fee income (FR-8, 9, 12) |
| Idempotency: key stored **in the same DB transaction** as the hold; duplicate → original result; same key + different params → 409 | 4 | **idempotency key**; **unique constraint** | hard case **1** test green (FR-10) |

**Pair 2 · Fraud chain + Notifications — 14 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| `FraudRule` chain: BlockedAccount → SinglePaymentLimit → DailyLimit (5k/30k, midnight reset) → Velocity (>5 in 60 s → block 10 min) | 8 | **Chain of Responsibility** (each check passes or rejects — pattern #4); **sliding window** | each rule unit-tested; rejects carry clear reasons (FR-18, FR-19) |
| `Notification` + channels (SMS/push/email) + `MessageTemplate` + listener on payment events; 3 retries → UNDELIVERED; **must never fail a payment** | 6 | **decoupling** (payment only publishes an event); **Observer pattern** via `ApplicationEventPublisher` (pattern #5); **at-least-once delivery** | hard case **5** test green (FR-22, FR-23) |

**Checkpoint Thu 11 Dec:** happy path + failure paths for ElectroCo; hard cases 1 & 5 green.

**Fri 12 Dec: midterm — nothing planned.**

### Wave 4 — Remaining billers + test hardening (Mon 9 → Thu 11 Dec)

**Pair 1 · AquaCo + TopUpNet — 14 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| AquaCo mock (SOAP-style **XML**, 2–4 s delay, rejects over-bill amounts) + adapter mapping their error codes | 6 | **error-code mapping** lives only in the adapter | hard case **3** test green |
| TopUpNet mock: replies "accepted", calls our callback minutes later; `CallbackHandler` dedupes repeats (second `success` ignored, still HTTP 200) | 6 | **callback/webhook**; **deduplication** | hard case **6** test green (FR-14) |
| `RetryScheduler` + `RetryCommand` (1/5/15 min re-query for Unknown) | 2 | — | scheduled re-query fires in a test |

**Pair 2 · Quality hardening — 14 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| JaCoCo coverage gate ≥70% on domain packages in GitHub Actions | 4 | **JaCoCo**; **coverage gate** | pipeline fails below 70% |
| Concurrency: hold/debit in one transaction, **lock the wallet row** (`SELECT … FOR UPDATE`), re-check balance inside the transaction | 6 | **race condition**; **pessimistic locking** | hard case **4** test: 100 concurrent → 0 negative balances |
| Timeout → `Unknown` (10 s), funds stay held, re-query resolves or waits for reconciliation | 4 | **scheduler** (`@Scheduled`); Unknown is **never auto-refunded** (brief §2.5) | hard case **2** test green |

**Checkpoint Mon 15 Dec:** hard cases 1–6 green; coverage ≥70%.

### Wave 5 — Reconciliation, support, money edge cases (Sat 13 → Mon 16 Dec)

**Pair 1 · Timeout resolution + commission — 14 h**

| Task | h | Done when |
| :-- | :- | :--- |
| Agent payments: 40% commission credited **only on Completed** (ledger entry by completion step) | 4 | FR-17 test: fail → no commission |
| Unknown resolution via re-query callbacks; refusal → Failed → Refunded | 4 | re-query tests |
| Refund flow of a Failed payment end-to-end (hold released, `Refunded` terminal) | 6 | demo + test |

**Pair 2 · Reconciliation + support endpoints — 16 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| Settlement file (CSV) + `ReconciliationService`: match on reference, classify `MISSING_IN_SETTLEMENT / MISSING_IN_PAYLINK / AMOUNT_MISMATCH / STATUS_MISMATCH`, persist report | 8 | **reconciliation**; **settlement file**; **discrepancy type** | hard case **7** test green (FR-26) |
| Support: search payment by reference + full history (FR-20); block/unblock, admins exempt (FR-21) | 8 | **role-based access** | API tests; audit rows written |

### Wave 6 — Change request, architecture, release (Mon 16 → Wed 17 Dec; freeze Wed evening)

**Pair 1 · ElectroCo v2 + ADRs + event evolution — 14 h**

| Task | h | Terms | Done when |
| :-- | :- | :--- | :--- |
| `ElectroCoV2Adapter`: new field names, **piasters** (350.00 EGP = 35000), **HMAC request signing**; behind a config switch | 5 | **request signing**; conversion only at the adapter boundary | git diff shows only integration + config changed (**5 pts**) |
| 3 ADRs in `docs/adr/`: architecture style, module communication, data ownership — each ≥2 options + trade-offs | 4 | **ADR** | docs complete (10 pts category) |
| Notifications + Reconciliation behind a broker (RabbitMQ) or app-level event bus + outbox | 5 | **message broker**; **outbox pattern** (event written in the same transaction as the change, then published) | broker down → payments still complete |

**Pair 2 · Release — 14 h**

| Task | h | Done when |
| :-- | :- | :--- |
| OpenAPI (springdoc → `/swagger-ui.html`), ≥20 endpoints; README: 2 commands | 3 | teammate runs a fresh clone |
| Load test (k6): 100 payments/s × 60 s vs mocks | 4 | numbers for the report (QA2) |
| Final report ≤15 pages (split: architecture M, money R, integration D, pipeline E) | 4 | uploaded |
| Demo video 8 min + prompt log (≥5 entries, ≥5 rejected AI answers with reasons) | 3 | uploaded with tag |

**Tag `final` + fresh-clone verification: all four, 1 h.**

## 3. Fairness ledger

At each Friday review, sum merged-PR hours per person (task hours ÷ 2 for pair tasks).
Target: everyone within ±3 h of 14 h/week. The next wave's lead/support split corrects drift.
Net effect: **everyone drives every subsystem at least once** — including payment core,
the ledger, and the adapters — before the individual discussion.

## 4. Deadline math (be honest about this)

Waves 1–2 fill week 1, waves 3–4 fill week 2 (midterm Fri 12 is deliberately free),
waves 5–6 fill week 3 with freeze **Wed 17** and tag **Thu 18**. Waves 5–6 fit **only
if** the Thu 11 checkpoint actually passes. The built-in safety valve, in drop order:
1. NetCo batch biller (brief-optional) — *already excluded from waves above*
2. FR-27/FR-28 (Could priority)
3. Admin UI polish

Never drop: state machine, idempotency, holds, hard cases 1–7, coverage gate, ElectroCo v2, ADRs.

## 5. Working agreement

- **Relations — write once, in the classes.** Entity associations (`@ManyToOne`) are the
  single source of truth; Hibernate generates the FK constraints into `V1__init.sql`.
  Never define a relation in hand-written SQL *and* an annotation (that is how schemas
  drift). Hand-add only what JPA cannot express (`CHECK (amount > 0)`, composite uniques).
- **Relation levels by module boundary:** within a module → class association *and* DB FK
  (unidirectional, no back-collections unless a real use case appears); across modules →
  DB-level FK only, the Java class keeps a plain UUID (packages stay decoupled).
- **Schema changes after `V1` ships = new Flyway script** (`V2__...`); never edit `V1`.
  Runtime runs `ddl-auto=validate` so entity/schema drift fails at startup.
- **ERD is the contract.** Entities and columns come from `docs/design/Erdiagram.puml`;
  anything not in the ERD (new tables, columns, services) is proposed to the team and
  agreed *before* it is implemented. ERD gaps (like hold expiry policy) get an explicit
  team decision, not a silent default.
- Branch `wave<N>-<subsystem>` per task → PR → reviewed by the **other pair** → squash-merge. `main` always deployable.
- Every task = a GitHub issue. Daily 15-min sync. Blocked >1 h → ask the partner; a pair blocked >1 day → escalate at sync and swap a task with the other pair.
- **TDD evidence** (10 pts): for ≥3 features, commits must show `test: failing test for X` → `feat: implement X` → `refactor: clean up X`. Each person contributes ≥1.
- AI discipline: name the tool in commits where AI wrote >50%; log prompts honestly in `docs/prompt-log.md` — rejected answers earn marks.
- **Every new endpoint gets its `@PreAuthorize` at creation time** — an endpoint without an
  explicit access rule is a review finding (team decision, user-model design §4).
