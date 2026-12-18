# ADR-0001: Architecture Style — Modular Monolith for PayLink

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owners:** PayLink team (architecture: Member A)
- **Phase:** Phase 1 foundation and Phase 2 evolution
- **Related:** [ADR-0002: Data Ownership](0002-data-ownership.md), ADR-0003: Module Communication (Member B)

## 1. Context: what PayLink is and what the brief forces us to optimise

PayLink is a bill-payment and wallet backend for Egypt. Customers and agents pay utility
bills (electricity, water, mobile top-up, internet) from a digital wallet. The company earns
a service fee on each payment, pays commission to agents, and **holds customers' money**
between the moment a payment starts and the moment the biller confirms or refuses it. A
double charge, a negative balance, or money refunded while the biller may still have received
the payment is a business and regulatory failure, not just a bug.

The assignment brief (`PayLink Year Work Project - Student Brief.pdf`) defines concrete
inputs that shape this decision:

- **Biller diversity (section 2.4).**
  - **ElectroCo:** REST/JSON, fast (under 1 second), synchronous confirmation.
  - **AquaCo:** SOAP-style XML over HTTP, 2–4 seconds, different field names/error codes,
    refuses amounts above the bill.
  - **TopUpNet:** REST/JSON, asynchronous: accepts first and later calls our callback with
    success/failure.
  - **NetCo:** optional daily batch CSV, no live inquiry.
  - **ElectroCo v2 change request:** field names change, amounts move from EGP to piasters,
    and requests must be signed; the core must not change.
- **Payment lifecycle (sections 2.5 and 2.6).** Eight states (`Initiated`, `FundsHeld`,
  `SentToBiller`, `Completed`, `Failed`, `Unknown`, `Rejected`, `Refunded`), fixed
  transitions, exact decimal money, holds before biller calls, 10-second live-biller
  timeout to `Unknown`, retries at 1/5/15 minutes up to three attempts, velocity/daily
  limits, tiered/fixed/percentage fees, promotions and 40% agent commission.
- **Eight hard cases (section 2.7).** Duplicate payment request; ElectroCo 12-second
  timeout; AquaCo refusal; concurrent spends from one wallet; SMS provider down;
  duplicate TopUpNet callback; settlement-file mismatch against a `Failed` payment; adding
  a new biller by changing only the integration and configuration.
- **Required modules (section 3.1).** Accounts and Wallet, Biller Catalog, Payment
  Processing, Biller Integration, Fees and Commissions, Notifications, plus extra modules
  for Fraud Checks and Reconciliation. The repo meets this with packages `account`,
  `wallet`, `catalog`, `payment`, `biller`, `fees`, `fraud`, `notification`, `support`,
  `audit`, `reconciliation`, `config`, `shared` and `exceptions`, plus a separate
  `mock-billers` Spring Boot application.
- **Patterns (section 3.4, and the brief's suggested list).** Adapter + Factory for billers,
  State for payments, Strategy for fees, Chain of Responsibility for fraud, Observer/outbox
  for notifications, Command/Scheduler for retries, Repository for persistence.
- **Quality attributes (section 3.3).** Correctness: zero double charges and zero negative
  balances; Performance: 100 payments/second for one minute against mock billers;
  Resilience: a biller outage does not stop other billers; Modifiability: adding/changing a
  biller touches only Biller Integration and configuration; Auditability: 100% of money
  movements audited with who/when/why; Testability: at least 70% line coverage on domain
  logic.
- **Phase 2 architecture requirement (section 3.4).** Build a layered or hexagonal modular
  monolith first, then evolve at least Notifications and Reconciliation to an event-driven
  or service-based style, with an ADR explaining the choice and alternatives. ElectroCo v2
  must be absorbed by changing only the ElectroCo integration and configuration.
- **Delivery constraints (section 4).** Student team, fixed deadlines, one repository, local
  Docker Compose deployment of app + database + mock billers, GitHub Actions pipeline, and
  an 8-minute demo including a failed-payment refund and ElectroCo v2.

The core tension is therefore: **money correctness wants one atomic transaction, while
biller variety and the Phase 2 change request want strict boundaries and replaceable
integrations.** The architecture has to give us both without turning a semester project into
a distributed-systems operation.

## 2. Decision

Adopt a **modular monolith by business capability for Phase 1**, implemented as one
deployable Spring Boot application (`com.paylink`) backed by one PostgreSQL 16 database,
with **`mock-billers` as a separate deployable** because it simulates external companies
(ElectroCo, AquaCo, TopUpNet), not PayLink itself. Use the modular interfaces and
transactional outbox as the seam for the Phase 2 evolution of Notifications and
Reconciliation.

Concretely, the decision is:

### 2.1 One application, one database for the money core

All PayLink business modules run in one JVM and share the `paylink` PostgreSQL database
(created by Flyway migrations `V1`–`V14`, validated by Hibernate `ddl-auto=validate`). This
allows the following to commit in a **single local ACID transaction**:

- the payment row and its state transition (`payments`, `payment_status_transitions`);
- the idempotency key/response (`idempotency_keys`);
- wallet holds and ledger entries (`holds`, `ledger_entries`, `wallets`);
- platform fee income and agent commission entries;
- the payment event outbox row (`payment_event_outbox`);
- the audit row (`audit_log`);
- refund request approval and refund ledger credit (`refund_requests` + wallet `REFUND`).

That local transaction is what directly answers hard cases 1 (duplicate request), 4
(concurrent wallet spend), 6 (duplicate TopUpNet callback/idempotency) and the refund part
of section 2.5. It also guarantees FR-25's “every money movement is audited” because audit
writes join the same transaction and roll back if the business change rolls back.

### 2.2 Modules are packages with public interfaces

The package layout follows the brief's module table and the actual code:

| Brief module | Package(s) in repo | Public responsibility / main classes | FRs covered |
|---|---|---|---|
| Accounts and Wallet | `account`, `wallet` | Registration/login/JWT, verification levels, users/customers/agents/staff; `WalletService` for wallets, ledger-based balances, holds, top-ups, refund credit, commission credit | FR-1–5, FR-12, FR-17, FR-25, FR-27 |
| Biller Catalog | `catalog` | `BillerCatalogService`, admin CRUD for billers/services/input fields, active checks, min/max amounts | FR-6, FR-7, FR-24 |
| Payment Processing | `payment` | `PaymentOrchestrator`, state machine classes `Initiated`, `FundsHeld`, `SentToBiller`, `Completed`, `Failed`, `Unknown`, `Rejected`, `Refunded`; idempotency, callback handling, retry, refunds, outbox | FR-8–14, FR-20, FR-27 |
| Biller Integration | `biller` | `BillerAdapter`, `BillerAdapterFactory`, ElectroCo v1/v2, AquaCo XML, TopUpNet callback/query; DTOs and signing at the edge | FR-14, FR-15; hard cases 2, 3, 6, 8; ElectroCo v2 |
| Fees and Commissions | `fees`, part of `payment` | `FeeService`, `FeeStrategy` (`FixedFee`, `PercentageFee`, `TieredFee`), `PromotionPolicy`, `AgentCommissionPolicy` | FR-16, FR-17 |
| Notifications | `notification` | `PaymentNotificationListener` (Observer consumer), `NotificationDeliveryService`, templates, channel gateway, retry/undelivered state | FR-22, FR-23; hard case 5 |
| Fraud Checks (extra) | `fraud` | `FraudRuleChain` + `BlockedAccountRule`, `DailyLimitRule`, `SinglePaymentLimitRule`, `VelocityRule` | FR-18, FR-19 |
| Reconciliation (extra) | `reconciliation` | CSV parser, `ReconciliationService`, reports/discrepancies, admin/support endpoints | FR-26; hard case 7 |
| Support / Audit / Config | `support`, `audit`, `config` | Support search/history/refunds/account block; append-only `AuditRecorder`; runtime `ConfigService` over `configuration_settings` | FR-20, FR-21, FR-24, FR-25 |

Rules:

- Other modules call **public service/interface methods** (for example `WalletService`,
  `FeeService`, `BillerCatalogService`, `AuditRecorder`, `ConfigService`,
  `BillerAdapterFactory`), not another module's repositories for writes. Data ownership and
  the narrow documented exceptions are in [ADR-0002](0002-data-ownership.md).
- `WalletService` is the only write path for wallets/ledger/holds; `PaymentOrchestrator`
  owns payment state; `AuditRecorder` is the only write path for `audit_log`.
- Plain Java/Spring interfaces and DTOs keep module dependencies acyclic enough to test
  (unit tests plus Testcontainers integration tests for real transactions/concurrency).

### 2.3 Protocols live at the edge: Adapter + Factory

Billers speak incompatible protocols, and the brief requires a new biller or ElectroCo API
version to touch only integration + configuration:

- `BillerAdapter` defines the normalized PayLink contract (`inquiry`, `pay`, callback/query
  as needed) in terms of `BillerRequest`/`BillerResponse`; `PaymentOrchestrator` never sees
  ElectroCo JSON, AquaCo XML or TopUpNet callback payloads.
- `BillerAdapterFactory` resolves an adapter by normalized biller code. Each adapter is a
  Spring bean whose bean name matches the catalog biller code (`ELECTROCO`, `AQUACO`,
  `TOPUPNET`).
- ElectroCo v1 and v2 both register under `ELECTROCO` with `@ConditionalOnProperty` on
  `paylink.billers.electroco.api-version` (`v1` default, `v2` when configured).
  `ElectroCoV2Adapter`, `ElectroCoV2*` DTOs and `ElectroCoRequestSigner` contain the new
  fields (`meterId`, `accountName`, `amountPiasters`, `currencyCode`, `billStatus`,
  `paymentReference`, `billerTransactionId`, `paymentStatus`), HMAC-SHA256 signing with
  `X-ElectroCo-Timestamp`/`X-ElectroCo-Signature`, 300-second tolerance, and EGP↔piaster
  conversion using `Money.toMinorUnits()`/`Money.ofMinor()`. `BillerAdapterFactory`,
  `PaymentOrchestrator`, `WalletServiceImpl`, `FeeService` and ledger/payment entities are
  unchanged by the v2 work.
- `mock-billers` is its own Spring Boot service with matching controllers, fault injection
  (`FaultAdminController`, fault modes) and v1/v2 endpoints/signature verification, so
  tests can reproduce the hard cases (12-second ElectroCo delay, AquaCo refusal, TopUpNet
  duplicate callback) over real HTTP.

### 2.4 Runtime configuration is data; deployment settings are environment

Business numbers from section 2.6 are stored in `configuration_settings` and read through
`ConfigService`: daily limits, min/max payment, fixed/percentage/tiered fee values,
promotion enabled/biller/dates, agent commission percentage, velocity thresholds, biller
timeout, retry delays/max attempts, notification retry limit. Admins can change these
values without redeploying (FR-24).

Secrets and deployment locations stay in environment variables/`application.properties`
(DB URL/user/password, `JWT_SECRET`, ElectroCo base URL, `ELECTROCO_API_VERSION`,
`ELECTROCO_HMAC_SECRET`, TopUpNet callback URL). They are never stored in database tables
or committed as real values.

### 2.5 State, fees and fraud use explicit patterns, not ad-hoc `if` chains

- **State:** `Payment` delegates transitions to `PaymentState` implementations
  (`Initiated`, `FundsHeld`, `SentToBiller`, `Completed`, `Failed`, `Unknown`, `Rejected`,
  `Refunded`); illegal transitions such as completing a `Failed` payment are rejected.
- **Strategy:** `FeeService` chooses `FixedFee`, `PercentageFee` or `TieredFee` from
  `fee_rules.rule_type`; `PromotionPolicy` checks active promotion dates/biller code for
  zero fee.
- **Chain of Responsibility:** `FraudRuleChain` runs `BlockedAccountRule` →
  `SinglePaymentLimitRule` → `DailyLimitRule` → `VelocityRule` before funds are held;
  failure rejects with a clear reason (FR-18, FR-19).
- **Observer/outbox:** `PaymentStatusChangeRecorder` writes a status transition and
  `payment_event_outbox` row atomically; `PaymentOutboxPublisher` polls and publishes
  `PaymentStatusChangedEvent`; consumers (`PaymentNotificationListener`,
  `PaymentRetrySchedulingConsumer`) record a `payment_event_receipts` row and do their own
  work idempotently.
- **Command/Scheduler:** `RetryScheduler` finds due `Unknown` payments by
  `next_retry_at`; `RetryCommand` re-queries the biller, and the plan (`retry_attempts`,
  `next_retry_at`) is persisted so a restart does not lose it.
- **Adapter/Factory and Repository** are listed above and in section 2.3.

### 2.6 Background work and Phase 2 evolution path

Current implementation:

- `PaymentOutboxPublisher` and `RetryScheduler` are Spring `@Scheduled` jobs
  (`SchedulingConfig`, disabled in unit tests via `paylink.scheduling.enabled=false`).
- `PaymentNotificationListener` consumes `PaymentStatusChangedEvent` through the in-app
  `PaymentEventBus` (Observer) and runs `NotificationDeliveryService` retry polling.
- Reconciliation is currently an admin/support REST upload flow over `SettlementCsvParser`
  and `ReconciliationService`; it has no separate deployable yet.
- `docker-compose.yml` starts `db` (PostgreSQL 16), `app` (root `Dockerfile`) and
  `mock-billers` (`mock-billers/Dockerfile`); `app` uses `depends_on` with the database
  healthcheck.

Phase 2 evolution required by the brief: evolve **Notifications** and **Reconciliation**
towards an event-driven or service-based style through a message broker/event bus (or an
equivalent service split) running in Docker Compose. This ADR intentionally keeps that as
a seam rather than splitting the money core: the transaction outbox, `PaymentEventBus`
publisher/consumer abstraction, idempotent receipts and separate `mock-billers` service
already give us a replaceable transport. **ADR-0003 (Member B)** compares the in-app event
bus option with an external broker (for example RabbitMQ) and records the chosen transport
and consumer/deployment details. Extraction candidate order: Notifications first (it
already has an event consumer and retry state), then Reconciliation (move CSV upload/report
workers; replace direct payment reads with a read model or event-driven feed).

### 2.7 Security and deployment

Spring Security uses stateless JWT validation; controllers enforce roles with
`@PreAuthorize` (customer/agent/admin/support endpoints). There is no server-side session
table. Root `Dockerfile` builds a Java 21 JRE Alpine image and runs as non-root; `mock-billers`
has its own equivalent Dockerfile. Flyway owns schema evolution; Hibernate only validates.

## 3. Options considered

### Option A — Layered monolith (`controller → service → repository`)

One Spring Boot application organized by technical layers, with biller/payment/wallet/fee
logic mixed inside shared layer packages.

**Pros**

- Familiar structure, fastest initial scaffolding.
- One deployable and one database.

**Cons**

- Boundaries are technical, not business. A change to ElectroCo v2, fees, or refunds can
  easily edit shared service/repository classes and break the brief's modifiability target.
- The six required modules would be only names in a diagram, not real ownership/interface
  boundaries.
- Harder to assign independent module tests or defend “existing modules unchanged” in the
  ElectroCo v2 report.

**Why we avoided it:** it does not meet the brief's module/interface requirement or its
add-a-biller change boundary, and it makes the audit/ownership rules harder to enforce.

### Option B — Modular monolith by business capability (chosen)

One deployable, one database, explicit packages/interfaces, edge adapters, state/fee/fraud
patterns, transactional outbox and config split as described in section 2.

**Pros**

- Keeps local ACID transactions for holds, ledger, payment state, idempotency, audit and
  outbox — directly serving correctness, auditability and hard cases 1/4/6/7.
- Module boundaries match the brief's module table and support independent unit tests,
  ownership review and a clear ElectroCo v2 change scope (only `biller` + properties/mock).
- Billers are isolated behind Adapter+Factory; fees behind Strategy; fraud behind a chain;
  payment states behind State; retries behind Command/Scheduler and persisted state.
- Simple local deployment: `docker compose up` starts db + app + mock-billers; one Maven
  build and one CI job cover the core modules.
- Gives an honest evolution seam for Phase 2: Notifications/Reconciliation can be extracted
  through the outbox/event bus without rewriting wallet/payment/ledger code.
- Matches the brief's explicit Phase 1 instruction: “design a layered or hexagonal modular
  monolith … and build it first in Phase 2; then evolve at least Notifications and
  Reconciliation.”

**Cons / trade-offs**

- Boundaries are not compiler-enforced across all JPA entities/repositories; they rely on
  service interfaces, package rules, tests and code review (documented in ADR-0002).
- The shared database and one deployment mean a bug or migration failure can affect all
  modules, and scaling is per application copy (scheduled jobs need coordination if
  multiple replicas run).
- Synchronous biller calls occupy a request thread up to the 10-second timeout; the
  design mitigates this with short transactions around the HTTP call and async callback
  support for TopUpNet, but load testing is still required.
- Notifications/Reconciliation are not yet independently deployable in this repo; that is
  the Phase 2 target, not a claim of the current state.

**Why we chose it:** it is the only option that satisfies both the monolithic ACID money
core and the brief's module/change-request/evolution requirements at student-team cost.

### Option C — Microservices / service-based split from the start

Separate services for Accounts/Wallet, Payments, Catalog, Biller Integration, Fees,
Notifications, Fraud and Reconciliation, each with its own deployment and ideally its own
database, communicating over HTTP or a message broker.

**Pros**

- Strong process boundaries and independent deployment/scaling.
- Fault isolation: notification/reconciliation outage would not affect payment requests.
- Could map cleanly to Phase 2 event-driven style if built with enough time.

**Cons**

- A payment spans hold + charge + ledger + idempotency + audit. With separate databases
  this becomes a saga/distributed transaction with compensation, exactly where hard cases
  1, 4 and 6 are won or lost. More failure states and reconciliation complexity than a
  local transaction.
- Significant operational/CI overhead for a small student team and fixed deadline:
  multiple services, Datasources/schemas, broker, service discovery, more Dockerfiles,
  contract tests, deployment/rollback steps, plus HTTP latency on the hot payment path.
- Reporting features (support history joins payment/ledger/notification/audit, settlement
  reconciliation joins payment/catalog) would need new APIs or read models before working.
- Exceeds the brief: it asks for modular monolith first and Phase 2 evolution of
  Notifications and Reconciliation, not a fully distributed money core; only the “Could”
  performance target (100 payments/s) might tempt splitting, and it should be measured
  before paying that cost.

**Why we avoided it now:** disproportionate correctness risk and delivery cost for Phase
1/2. We keep the modular interfaces and outbox so notifications/reconciliation can be
extracted later, with a dedicated ADR before splitting any money table/transaction.

### Option D — Serverless functions or event-driven black box

Offload payment steps to independent functions/queues triggered by events from day one.

**Pros**

- Scales per function and isolates biller integrations naturally.
- Pay-per-use infrastructure.

**Cons**

- Needs a broker, durable orchestration and distributed idempotency from the start;
  local Docker demonstration and debugging become harder.
- The brief requires a local Compose stack and a clear architecture style; serverless
  hides transactions and module boundaries behind platform services.
- No advantage for the target load before measurement and conflicts with the local
  database/transaction correctness approach chosen for money.

**Why we avoided it:** it adds distributed operational complexity without solving a
problem PayLink has in Phase 1, and it weakens the single-transaction audit/ledger
guarantee we need.

### Comparison

| Criterion (from PayLink brief) | A: Layered monolith | B: Modular monolith (chosen) | C: Microservices now | D: Serverless/event-first |
|---|---|---|---|---|
| Zero double charges / negative balances (correctness) | Local ACID, but boundaries weak | Local ACID across wallet/payment/ledger/audit | Sagas/compensation needed | Distributed workflow/idempotency needed |
| Modules & interfaces (3.1) | Cosmetic | Explicit packages + public services | Strong process boundaries | Function/service boundaries |
| New biller / ElectroCo v2 only integration+config (modifiability) | Hard to prove; cross-cutting edits likely | Adapter+Factory+property switch; core untouched | Possible, but more contracts/ops | Possible, but more deployment wiring |
| Biller outage resilience (3.3) | Per-adapter timeouts possible | Adapter timeouts, Unknown state, async callbacks | Good isolation | Good per-function isolation |
| 8 hard cases + 70% coverage | Harder to isolate tests | Unit + Testcontainers IT + mock-billers reproducible | More distributed test infrastructure | Hardest local reproduction |
| Phase 2 Notification/Reconciliation evolution | No seam beyond classes | Outbox + in-app event bus seam | Already split (over-built for Phase 1) | Already event-driven (over-built) |
| Local Docker Compose + CI cost/deadline | Lowest | Low | High | High |
| Fit for PayLink deliverables | Too weak boundaries | Best balance | Over-engineered for Phase 1/2 | Poor fit for local DB correctness |

## 4. Consequences

### Positive

- Hold, payment state, ledger entries, idempotency, outbox and audit commit or roll back
  together, supporting correctness, FR-25 auditability and the refund/duplicate hard
  cases.
- The six+ modules are real packages with public interfaces, matching the brief's module
  table and enabling unit/integration tests at module boundaries.
- Biller protocol differences are contained in `biller/*` and `mock-billers`; ElectroCo v2
  is implemented by new DTOs/adapter/signing plus `ELECTROCO_API_VERSION` configuration
  and does not edit payment, wallet or fee code.
- State, Strategy, Chain of Responsibility, Adapter+Factory, Observer/outbox and
  Command/Scheduler each solve a named PayLink problem (section 2.5), giving clear pattern
  evidence for the report and individual discussion.
- Runtime business rules can change via FR-24 without redeploy; secrets stay outside the
  database.
- Local Compose and CI are simple; `mock-billers` can inject slow/failing/duplicate
  behaviours to exercise hard cases.

### Negative and risks

- **Module boundary erosion:** JPA entities cross packages (for example `Payment`
  references `Wallet`, `User`, `BillerService`); without review someone can inject another
  module's repository and write its tables. ADR-0002 lists owners and current exceptions.
- **Shared-database availability and scaling:** one PostgreSQL primary and one application
  deployment (local compose) have no automatic failover; multi-replica scheduling needs a
  leader or DB claim strategy.
- **Transaction/lock contention:** wallet row locks are necessary for concurrent spends
  (hard case 4) but must not be held across the biller HTTP call; otherwise a 10-second
  timeout blocks other payments on that wallet and hurts the 100 payments/s target.
- **Event bus is currently in-process:** the outbox/consumer seam exists, but a real
  external broker / extracted notification/reconciliation service in Compose is still the
  Phase 2 evolution item; its choice belongs to ADR-0003.
- **Performance target not yet proven:** 100 payments/s sustained for 1 minute is a brief
  "expected" measurable NFR; this ADR cannot claim it without the documented mock-biller
  load test. The design avoids unnecessary network hops and long transactions but still
  needs measurement and tuning (indexes, connection pool, scheduler polling).
- **Operational gaps to close for the brief:** production-style deploy/health-check/rollback
  and full pipeline image deployment are separate pipeline deliverables; local compose is
  not a highly available deployment.

### Mitigations

- Enforce module interfaces and the ADR-0002 table ownership map in code review; replace
  the listed exceptions (support status update, fraud temporary block, receipt writes)
  with owner services as modules stabilise.
- Keep transactions around DB work only: hold/reserve in a short transaction, perform the
  external biller call outside the DB transaction, finalize/refund in another short
  transaction; retain unique constraints (`idempotency_key`, one `holds.payment_id`, one
  pending refund request) and pessimistic wallet lock.
- Keep outbox publishing/retries idempotent with `payment_event_receipts`; let ADR-0003
  choose the external broker/in-app bus and Compose topology for notifications and
  reconciliation; make schedule polling safe for multiple replicas via claim/lock before
  scaling.
- Keep secrets in environment variables and add least-privilege DB roles when moving to
  separate schemas/services.
- Run the required performance/load test against `mock-billers` and record results; add
  indexes only where measured queries need them.

## 5. Quality attribute analysis (brief section 3.3 / report one-page analysis)

### Correctness

- Local ACID transactions plus database constraints give one authoritative state for
  payment, hold, ledger, idempotency, refund and audit.
- Wallet balances are computed from immutable ledger entries; pessimistic locking
  (`findByIdForUpdate`) prevents two concurrent spends from both passing the balance check.
- Payment state transitions are restricted by State pattern and persisted in
  `payment_status_transitions`; `Unknown` is never auto-refunded until biller confirmation/
  reconciliation resolves it.
- Trade-off: distributed failure modes are mostly moved to the external biller boundary
  (timeouts/callbacks/reconciliation), not eliminated.

### Performance

- In-process calls avoid network hops between PayLink modules. Only the biller HTTP call
  and mock billers are remote.
- The intended transaction shape is split into short DB transactions around the external
  call; indexes support payment lookup by customer/created time, due retries, ledger by
  payment/wallet, pending outbox and notification retry polling.
- Trade-off: the shared PostgreSQL database and per-wallet serialization are the likely
  bottleneck for 100 payments/s; scheduled `@Scheduled` jobs each app instance need care
  under multiple replicas. Measure against mock billers and scale the app horizontally
  only after making publisher/retry polling safe.

### Availability / resilience

- Stateless JWT security means app instances can restart without losing sessions; payment,
  retry, outbox and notification state persist in PostgreSQL, so a crash/restart resumes
  pending work.
- Biller isolation is at the adapter boundary: timeouts become `Unknown` with funds held,
  refusals become `Failed` and release the hold, asynchronous TopUpNet callbacks are
  idempotent. An outage or slowness in one adapter/biller does not block others.
- Notification provider failure is caught and retried up to three times and marked
  undelivered; it never rolls back a completed payment (hard case 5).
- Trade-off: local Compose has a single app and single DB (no failover/replication);
  production HA would require replicated PostgreSQL, multiple app replicas and scheduler
  leadership.

### Modifiability

- Adding a biller touches catalog seed/config (FR-24/catalog admin), a new
  `BillerAdapter` + DTOs under `biller/<code>`, and `mock-billers` contract/controller;
  payment/wallet/fee/ledger modules stay unchanged.
- ElectroCo v2 is the concrete proof: changes are confined to `biller/electroco`
  (`ElectroCoV2Adapter`, v2 DTOs, `ElectroCoRequestSigner`, config wiring),
  `mock-billers` v2 endpoints/verifier and `application.properties`/env switch; the rest
  of the system sees normalized `BillerRequest`/`BillerResponse`.
- Fee changes are `FeeStrategy`/`fee_rules`/`configuration_settings`; fraud changes are a
  new `FraudRule` in the chain; retry timing/attempts are config keys.
- Trade-off: shared Flyway migrations and some cross-module entities mean schema changes
  still need coordination; ADR-0002 owns the review rules.

### Auditability and testability

- `AuditRecorder` writes append-only `audit_log`; wallet money movements, payment
  transitions, refunds, support/admin actions and search actions are recorded with
  who/what/why. `SupportService` builds payment history from transitions, ledger,
  notifications and audit rows.
- Tests cover unit rules/strategies/adapters, MockMvc controller tests, and Testcontainers
  PostgreSQL integration tests for real transactions/hard cases; `mock-billers` enables
  deterministic fault scenarios.
- Trade-off: Testcontainers requires Docker, so full IT execution depends on CI/Docker
  availability; the JaCoCo gate in the current build is lower than the brief's 70% target
  and needs to be raised with domain-logic coverage in the final phase.

## 6. Follow-up decisions and links

- **[ADR-0002: Data Ownership](0002-data-ownership.md)** — table ownership, cross-module
  access/interfaces, exceptions, migration discipline and extraction path.
- **ADR-0003 (Member B): Module Communication** — compare in-app `PaymentEventBus` vs
  external broker (for example RabbitMQ) for the brief's Phase 2 evolution of Notifications
  and Reconciliation, including Docker Compose topology, delivery/idempotency semantics.
- Run and document the mock-biller load test for the 100 payments/s target; make
  outbox/retry polling replica-safe before horizontal scaling.
- Complete the pipeline/deployment deliverables (coverage threshold, images, local deploy
  health check and rollback step) separately from this architecture decision.
