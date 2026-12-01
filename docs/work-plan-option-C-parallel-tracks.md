# PayLink — Phase 2 Plan · OPTION C: Parallel tracks, rebalanced hours

> One of two candidate plans (see `work-plan.md` for the comparison).
> Model: **fixed module owners, 4 parallel tracks, interface-first** — the fastest plan on
> paper — with tasks *moved between people* so every person lands at ~14–16 h/week.
> Team: Mohamed (M), Rahma (R), Dima (D), Eman (E) · Phase 2 due **Fri 18 Dec** · Midterm **Thu 12 Dec**
> Budget: **10–15 h per person per week** (~50 h/week team capacity).

**Honest caveat:** this plan is fair in *hours* but not in *learning spread* — each person
still owns one lane for all 3 weeks (Rahma owns all money logic, Eman all quality work).
Mitigation below (§5): every owner must co-review one foreign PR per week.

---

## 1. Tracks & owners (with the rebalance applied)

| Track | Owner | What they own |
| :--- | :--- | :--- |
| **A. Payment core** | Mohamed | Orchestrator, state machine, idempotency, timeouts, support/admin endpoints, ADRs, ElectroCo v2 |
| **B. Wallet & money** | Rahma | Schema/migrations, accounts, ledger, holds, concurrency locking, reconciliation |
| **C. Integration & mocks** | Dima | Biller adapters + mocks, catalog, OpenAPI/README, load test |
| **D. Quality & policies** | Eman | Fees, fraud chain, notifications, commission, wallet endpoints, CI/coverage, video |

## 2. Week 1 — Foundations & first vertical slice (Sat 29 Nov → Fri 5 Dec)

Goal: a logged-in customer pays an ElectroCo bill end-to-end on the happy path.

| # | Task | Owner | h | Terms | Done when |
| :-- | :--- | :-- | :- | :--- | :--- |
| 1.1 | Interface skeletons: packages (`wallet`, `payment`, `biller`, `fee`, `fraud`, `notification`, `audit`, `config`, `api`) + `BillerPort`, `WalletService`, `PaymentService` interfaces — **interface-first**, so no track waits on another | M | 3 | **interface-first** (code against agreed interfaces, not implementations) | interfaces compile; every track has an issue to implement against |
| 1.2 | Flyway `V1__init.sql`: ≥10 tables (users, wallets, ledger_entries, payments, payment_status_history, billers, biller_services, input_fields, fee_rules, audit_log, notifications, idempotency_keys). Money = `NUMERIC(12,2)`, never float | R | 8 | **Flyway** (numbered SQL scripts, applied in order); **DDL**; **transaction** | `docker compose up` migrates a clean DB |
| 1.3 | Register (basic level) + login: phone + password, BCrypt, session token | R | 6 | **password hashing**; **authentication vs authorization** | register → login → 401 on wrong password (API test, FR-1) |
| 1.4 | Wallet endpoints: balance (available+held), top-up → ledger entry + audit row; balance computed from ledger, never stored-and-edited | E | 6 | **ledger entry** (immutable row); **available vs held**; **audit trail** (who/when/why — FR-25) | top-up works; ledger sum = displayed balance (tested) |
| 1.5 | Biller Catalog: admin CRUD + customer list with required input fields; seed ElectroCo/AquaCo/TopUpNet/NetCo | D | 4 | **CRUD**; **seed data** | admin add/disable; disabled hidden from customers (FR-6, FR-7) |
| 1.6 | Mock-biller framework with fault modes (`healthy/slow/refuse/timeout`) + ElectroCo mock (REST/JSON, fast) | D | 6 | **mock server**; **fault mode** | mock runs in compose |
| 1.7 | `ElectroCoAdapter` (REST/JSON) | D | 4 | **adapter** (pattern #1); **DTO**; **timeout** = 10 s | inquiry + pay via adapter works in compose |
| 1.8 | Payment happy path: limits → inquiry → fee → hold → biller → complete; hold = 2 ledger entries | M | 10 | **orchestration**; **hold** (debit available, credit held) | demo: pay a bill, ledger shows hold→charge→fee (FR-8, 9, 12) |
| 1.9 | `FeeStrategy` + `FixedFee` from config; `FeeCalculator` | E | 6 | **Strategy pattern** (pattern #2); **config table** | ElectroCo inquiry shows 2.50 fee (FR-16) |
| 1.10 | CI: JaCoCo coverage report + <70% gate on domain; one Testcontainers DB test | E | 4 | **JaCoCo**; **coverage gate**; **Testcontainers** (real Postgres in Docker for tests) | pipeline fails below 70% |

**Fairness check W1:** M 13 · R 14 · D 14 · E 16 ✓

### Review Fri 5 Dec (~1 h): demo the vertical slice; re-estimate week 2.

## 3. Week 2 — Failure, concurrency, async (Sat 6 → Thu 11 Dec)

Goal: hard cases 1–6 automated and green. **Fri 12 Dec = midterm, nothing planned.**
⚠️ Tightest week — if the Friday review shows slippage, move W2.6 to week 3 now.

| # | Task | Owner | h | Terms | Done when |
| :-- | :--- | :-- | :- | :--- | :--- |
| 2.1 | State machine: 8 `PaymentState` classes, transitions exactly per §2.5, illegal rejected + logged to `payment_status_history` | R | 8 | **State pattern** (pattern #3); **terminal state** | all legal transitions pass, all illegal rejected (FR-11) |
| 2.2 | Timeout → `Unknown` (10 s), funds stay held, `@Scheduled` re-query at 1/5/15 min; Unknown **never auto-refunded** | R | 8 | **scheduler**; **retry with backoff** | hard case **2** green |
| 2.3 | Idempotency: key stored **in the same transaction** as the hold; duplicate → original result; conflicting params → 409 | M | 6 | **idempotency key**; **unique constraint** | hard case **1** green (FR-10) |
| 2.4 | AquaCo mock (SOAP-style XML, 2–4 s, rejects over-bill) + adapter with error-code mapping | D | 8 | **error-code mapping** lives only in the adapter | hard case **3** green |
| 2.5 | TopUpNet mock (async, calls back later) + `CallbackHandler` that dedupes repeats (2nd `success` ignored, HTTP 200) | D | 8 | **callback/webhook**; **deduplication** | hard case **6** green (FR-14) |
| 2.6 | Fraud chain: BlockedAccount → SinglePaymentLimit → DailyLimit (5k/30k, midnight reset) → Velocity (>5/60 s → block 10 min); config-driven values | M | 8 | **Chain of Responsibility** (pattern #4); **sliding window** | rules unit-tested; rejects carry clear reasons (FR-18, FR-19) |
| 2.7 | Concurrency: hold/debit in one transaction, wallet-row lock (`SELECT … FOR UPDATE`), balance re-checked inside the transaction | E | 8 | **race condition**; **pessimistic locking** | hard case **4**: 100 concurrent → 0 negative balances |
| 2.8 | Notifications: entity + SMS/push channels + templates + event listener; 3 retries → UNDELIVERED; never fails a payment | E | 4 | **decoupling**; **Observer pattern** via Spring events (pattern #5); **at-least-once delivery** | hard case **5** green (FR-22, FR-23) |
| 2.9 | Agent payments + 40% commission credited **only on Completed** | E | 4 | — | FR-17: fail → no commission |

**Fairness check W2:** M 14 · R 16 · D 16 · E 16 ✓

**Checkpoint Thu 11 Dec:** hard cases 1–6 green, coverage ≥70%, compose runs everything.

## 4. Week 3 — Integration, change request, release (Sat 13 → Wed 17, freeze; tag Fri 18)

| # | Task | Owner | h | Terms | Done when |
| :-- | :--- | :-- | :- | :--- | :--- |
| 3.1 | Reconciliation: settlement CSV + `ReconciliationService`, discrepancy types (MISSING_IN_SETTLEMENT / MISSING_IN_PAYLINK / AMOUNT_MISMATCH / STATUS_MISMATCH), report persisted | R | 5 | **reconciliation**; **settlement file** | service unit-tested |
| 3.2 | Settlement-file parsing + mock file drop (shared with 3.1; Dima owns the parsing half) | D | 5 | **CSV parsing** | files flow into the service |
| 3.3 | Hard case 7 test: settlement says paid, we say Failed → flagged | R | 4 | — | FR-26 test green |
| 3.4 | Support/admin endpoints: search by reference + full history (FR-20), block/unblock admins exempt (FR-21), refund approval (FR-27), daily totals (FR-28) | M | 8 | **role-based access** | API tests; audit rows written |
| 3.5 | Event-driven evolution: Notifications + Reconciliation behind a broker (RabbitMQ) in compose + outbox | M + E | 4 + 4 | **message broker**; **outbox pattern**; **ADR** | broker down → payments still complete; ADR-3 written |
| 3.6 | 3 ADRs in `docs/adr/`: architecture style, module communication, data ownership; each ≥2 options + trade-offs | M | 3 | — | 10-pt category complete |
| 3.7 | **ElectroCo v2 change request**: new field names, piasters (350.00 EGP = 35000), HMAC request signing; v2 adapter + config switch only | M | 6 | **request signing**; conversion at adapter boundary only | git diff shows only integration + config changed (**5 pts**) |
| 3.8 | OpenAPI (springdoc → `/swagger-ui.html`), ≥20 endpoints; README: clone → `docker compose up` | D | 4 | **OpenAPI/Swagger** | teammate verifies on fresh clone |
| 3.9 | Load test (k6): 100 payments/s × 60 s vs mocks, <1% unexpected errors | D | 6 | **k6**; **connection pool** sizing | numbers captured for report (QA2) |
| 3.10 | Pipeline final: push → build/lint/tests/coverage/images; `main` → local deploy + health check + documented rollback | E | 4 | **rollback step** | brief §4.2-6 satisfied |
| 3.11 | Final report ≤15 pages: architecture (M), money/ledger+tests (R), integration+v2 (D), pipeline+quality (E) | all | 4 ea | — | uploaded |
| 3.12 | Pattern catalogue notes: per pattern — problem, before-code, AI prompt+answer, **your critique** (graded), final code, folder map | all | 3 ea | — | 5 patterns documented |
| 3.13 | Demo video 8 min (pay → failed → refund → pipeline deploy) + prompt log (≥5 entries, ≥5 rejected AI answers) | E edits | 3 + 1 ea | — | uploaded |
| 3.14 | Deployment comparison: local vs VM vs managed container (cost, scaling, risk) | D | 2 | — | one page |
| 3.15 | **Tag `final`** + fresh-clone verification (compose up → app up, pipeline green) | E | 1 | — | brief "done when" satisfied |

**Fairness check W3:** M ~17 · R ~16 · D ~17 · E ~16 ✓ (±1 h — corrected at review)

NetCo batch is **not assigned** — it's first on the drop list (brief-optional).

## 5. Fairness ledger & cross-learning (compensates for fixed lanes)

- **Running hours table** in this file, updated at every Friday review; the next week's task list is steered to keep everyone within ±2 h of target.
- **Cross-review rule:** each person reviews ≥1 PR from another lane every week — so by the discussion, everyone has read (if not written) every module.
- **Pattern notes are per-person** (3.12), so everyone documents a pattern from a lane that isn't theirs → forced reading of foreign code.

## 6. Working agreement & safety valve

- Branches `feature/<module>-<name>` → PR → 1 review → squash-merge; `main` deployable.
- Every task = a GitHub issue; daily 15-min sync; blocked >1 h → ask the track buddy.
- **TDD evidence** (10 pts): ≥3 features with `test: failing test for X` → `feat: implement X` → `refactor: clean up X`; each person contributes ≥1; Eman collects them.
- AI discipline: name the tool in commits where AI wrote >50%; honest prompt log — rejected answers earn marks.
- **Drop order** if behind: 1) NetCo batch 2) FR-27/FR-28 3) admin UI polish. **Never drop:** state machine, idempotency, holds, hard cases 1–7, coverage gate, ElectroCo v2, ADRs, prompt log.

## 7. Grading checklist (70 pts)

- [ ] Working system, ≥3 billers, documented API — **10**
- [ ] TDD evidence + >70% domain coverage — **10**
- [ ] 5 design patterns with critique — **10**
- [ ] 3 ADRs + quality analysis + event-driven evolution — **10**
- [ ] ElectroCo v2 absorbed by integration only — **5**
- [ ] Pipeline, local deploy, health check, rollback, deployment comparison — **10**
- [ ] Final report + README + demo video — **5**
- [ ] Individual discussion — **10** — mitigated by the cross-review rule, but weaker than Option B here
