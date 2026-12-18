# ADR-0002: Data Ownership — One PayLink Database, One Owning Module per Table

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owners:** PayLink team (data ownership: Member A)
- **Phase:** Phase 1/2 data model and Phase 2 extraction path
- **Related:** [ADR-0001: Architecture Style](0001-architecture-style.md), ADR-0003: Module Communication (Member B)

## 1. Context: the PayLink data problem

[ADR-0001](0001-architecture-style.md) chooses a modular monolith: one PayLink Spring Boot
application, one PostgreSQL 16 database, and business packages matching the brief's modules
(Accounts and Wallet, Biller Catalog, Payment Processing, Biller Integration, Fees and
Commissions, Notifications, plus Fraud Checks and Reconciliation). `mock-billers` is a
separate service simulating external billers and does not share PayLink's database.

PayLink's requirements make data ownership a correctness issue, not a documentation
exercise:

- **Money invariants (brief sections 2.2, 2.5, 2.6; FR-4, FR-5, FR-11, FR-12).** Balances are
  never stored as a mutable number; they are derived from immutable `ledger_entries` rows.
  A wallet has available and held buckets. A hold is placed before the biller is called and
  is released or converted only along allowed payment transitions. Hard case 4 requires two
  simultaneous spends from one wallet to produce one success and one rejection with no
  negative balance.
- **Idempotency and callbacks (FR-10, FR-14; hard cases 1 and 6).** A repeated
  `Idempotency-Key` must return the original payment, not create a second charge; a duplicate
  TopUpNet success callback must complete the payment once. This needs durable uniqueness on
  `idempotency_keys` and payment/state handling, not in-memory deduplication.
- **Auditability (FR-25, NFR: 100% of money movements audited with who/when/why).**
  Every wallet movement, payment transition, refund decision and admin action must appear in
  `audit_log`. If an audit write commits separately from the money movement, the trail can
  describe money that never moved or miss money that did.
- **Refund workflow (FR-27; brief section 2.5).** A customer requests a refund of a
  `Completed` payment; support approves or rejects; approval moves `COMPLETED → REFUNDED`,
  credits the wallet's available balance with a `REFUND` ledger entry, updates the cached
  idempotency response, records the transition/outbox event and writes audit rows. Only one
  `PENDING` request per payment is allowed; rejected requests remain history and allow retry.
  All of these changes must be one atomic decision.
- **Retries and async notifications (FR-13, FR-22, FR-23; hard cases 2, 5).** An ElectroCo
  timeout after 10 seconds becomes `Unknown` with funds still held; re-query attempts at
  1/5/15 minutes (max 3) are persisted on the payment. A failed SMS/email/push is retried
  three times and marked undelivered, but notification failure must never roll back a
  completed payment.
- **Reconciliation (FR-26; hard case 7).** The nightly settlement comparison uses PayLink
  payments and biller settlement data; a settlement line for a PayLink `Failed` payment must
  be flagged for support review. It needs cross-module reads but must write only its own
  report/discrepancy tables.
- **ElectroCo v2 / new biller change (brief section 2.4 and 3.3/3.4; hard case 8).** Adding
  a biller or switching ElectroCo to v2 (new field names, piasters, HMAC signing) must touch
  only Biller Integration and configuration, not core payment, wallet, ledger or fee data
  model/code.
- **Implementation reality (migrations `V1`–`V14`).** All tables currently live in one
  PostgreSQL database/schema; `V3__alter_to_entity_model.sql` renamed and reshaped many
  tables; later migrations added refund requests, outbox/receipts, notifications templates,
  reconciliation counts and configuration keys. The schema is managed by Flyway; Hibernate
  has `ddl-auto=validate` and never creates tables.

So we need clear ownership even though the database is physically shared, and we need a
credible path to separate Notifications/Reconciliation in Phase 2 without breaking the
money core.

## 2. Decision

Use **one PayLink PostgreSQL database for Phase 1/2 with logical table ownership by module**.
Every table has exactly one owning package. The ownership map and rules below are part of
the team's definition of done for pull requests and the ElectroCo v2 / new-biller report.

### 2.1 Ownership map

| Owning module / package | Tables in repo | Primary owner classes / responsibility | Requirements |
|---|---|---|---|
| **account** (`com.paylink.account`) | `users`, `customers`, `agents`, `admins`, `support_employees` | `User`/subtypes, `AuthService`, `JwtService`, `StaffSeeder`; identities, roles, verification level, account status, daily-limit overrides, agent commission rate | FR-1, FR-2, FR-17 (rate), FR-21 (status field), auth/security |
| **wallet** (`com.paylink.wallet`) | `wallets`, `holds`, `ledger_entries` | `WalletService`/`WalletServiceImpl`, `WalletRepository`, `HoldRepository`, `LedgerEntryRepository`; balances from ledger, top-ups, holds, conversion/release, fee-income entries, refund/commission credits | FR-3, FR-4, FR-5, FR-12, FR-17 (credit), FR-25 (audit), FR-27 (credit) |
| **catalog** (`com.paylink.catalog`) | `billers`, `biller_services`, `input_fields` | `Biller`, `BillerService`, `InputField`, `BillerAdminService`, `BillerCatalogService`; active billers/services, min/max amounts, input-field definitions | FR-6, FR-7, FR-24 (availability), hard case 8 |
| **payment** (`com.paylink.payment`) | `payments`, `payment_status_transitions`, `idempotency_keys`, `bill_inquiries`, `refund_requests`, `payment_event_outbox`, `payment_event_receipts` | `Payment`/states, `PaymentOrchestrator`, `PaymentStatusChangeRecorder`, `RefundRequestService`, `RetryScheduler`/`RetryCommand`, outbox publisher | FR-8–FR-14, FR-20 (source data), FR-27, hard cases 1/2/3/6 |
| **fees** (`com.paylink.fees`) | `fee_rules` | `FeeRule`, `FeeRuleRepository`, `FeeService`, `FeeStrategy` implementations (`FixedFee`, `PercentageFee`, `TieredFee`), `PromotionPolicy`; rule type links to a service, numbers live in `configuration_settings` | FR-16, FR-17 (commission basis) |
| **notification** (`com.paylink.notification`) | `notifications`, `message_templates` | `Notification`, `MessageTemplate`, `PaymentNotificationListener`, `NotificationDeliveryService`, `NotificationGateway`; templates for COMPLETED/FAILED per SMS/PUSH/EMAIL, status/retry/undelivered | FR-22, FR-23; hard case 5 |
| **reconciliation** (`com.paylink.reconciliation`) | `settlement_reports`, `settlement_discrepancies` | `SettlementCsvParser`, `ReconciliationService`, `SettlementReport`, `SettlementDiscrepancy`; daily biller settlement comparison and flagged differences | FR-26; hard case 7 |
| **audit** (`com.paylink.audit`) | `audit_log` | `AuditRecorder` (single append path), immutable `AuditLog`, `AuditLogRepository` (deliberately extends marker `Repository`, not `JpaRepository`, so no generic delete/update) | FR-25, NFR auditability |
| **config** (`com.paylink` root: `ConfigService`, `ConfigurationSetting`, `ConfigurationSettingRepository`) | `configuration_settings` | Runtime business keys seeded by Flyway: limits (`limit.daily.basic`, `limit.daily.verified`, `limit.payment.min/max`, `limit.daily.zone`), fees (`fee.fixed.amount`, `fee.percentage.*`, `fee.tiered.*`), promotion (`promotion.*`), commission (`commission.agent.percentage`), velocity (`velocity.*`), biller timeout/retry (`biller.timeout_seconds`, `retry.unknown.*`), notifications (`notification.max_retries`) | FR-24; section 2.6 |
| **fraud** (`com.paylink.fraud`) | _none of its own_ | `FraudRuleChain` + `BlockedAccountRule`, `SinglePaymentLimitRule`, `DailyLimitRule`, `VelocityRule`, `FraudSupport`; evaluates against payment/account/config data. Temporary velocity block is stored on `customers.blocked_until` (documented exception) | FR-18, FR-19 |
| **support** (`com.paylink.support`) | _none of its own_ | `SupportService`/controller: payment search/history joins, account block/unblock, refund review endpoints; writes `users.status` as a documented exception (or delegates in future) | FR-20, FR-21, FR-27 review |
| **biller integration** (`com.paylink.biller`) | _none_ | `BillerAdapter`, `BillerAdapterFactory`, `ElectroCoAdapter`/`ElectroCoV2Adapter`, `AquaCoAdapter`, `TopUpNetAdapter`, protocol DTOs/signers; HTTP integration only, no PayLink tables | FR-14, FR-15, v2 change; hard cases 2, 3, 6, 8 |

Notes:

- `users` is the single identity table; `customers`, `agents`, `admins` and
  `support_employees` are JOINED subtypes keyed by `users.id` (`V3`). Other modules reference
  the `users.id` UUID or read the `User` hierarchy through the account module.
- `bill_inquiries` stores the latest/requested bill inquiry result per payment so the
  customer can see amount/fee/total before paying (FR-8); it is payment-owned cache/history,
  not catalog data.
- `mock-billers` has no PayLink database. Its `ElectroCoBillStore`/`AquaCoBillStore` and
  fault injector are in-memory simulator state, intentionally separate from production
  tables.

### 2.2 Access rules

1. **One writer per table.** Only the owning module's services/repositories write its
   tables. Cross-module writes go through the owner's public service/interface, never
   through another package's repository.
2. **Writes that are part of one business action join the caller's transaction.** Owner
   services use Spring `@Transactional` (`REQUIRED` by default; `PaymentStatusChangeRecorder`
   qualifies itself `MANDATORY` where it must run inside an active payment transaction). In
   practice:
   - `AuthService` (account) calls `WalletService.createForUser(...)` when registering a
     customer/agent; the wallet is created in the same registration transaction.
   - `PaymentOrchestrator` (payment) calls `WalletService.holdFunds(...)`,
     `convertHold(...)`, `releaseHold(...)`, `recordFeeIncome(...)` and
     `creditCommission(...)` (via `AgentCommissionPolicy`/`FailedPaymentRefund`), each
     joining the payment transaction.
   - `RefundRequestService` (payment) calls `WalletService.refundPayment(...)` when support
     approves a refund, in the same transaction that updates `refund_requests`, transitions
     the payment and audits the decision.
   - Every module writes audit rows through `AuditRecorder.record(...)`, which joins the
     caller's transaction; a rolled-back money move leaves no audit claim (FR-25).
3. **Public interfaces are the cross-module contract.** Main seams:
   - `WalletService` — wallet creation, balance reads, top-up, hold/release/convert, fee
     income, commission credit, refund credit, owner validation.
   - `AuditRecorder` — append-only audit write.
   - `FeeService` — calculates fee/total for a catalog service; `PromotionPolicy` reads
     `ConfigService` and clock.
   - `BillerCatalogService` — active biller/service/input-field reads used by payment and
     adapters.
   - `ConfigService` — typed reads of `configuration_settings`.
   - `PaymentStatusChangeRecorder` — writes status transitions and outbox events for the
     payment module.
   - `BillerAdapterFactory` / `BillerAdapter` — normalized biller calls.
   - `PaymentEventBus` / `PaymentEventConsumer` — in-process observer seam for outbox
     events.
4. **Cross-module references are UUIDs or read-only JPA navigations.** Examples:
   `ledger_entries.payment_id` and `holds.payment_id` are UUID columns (Hold also has a
   database FK `fk_holds_payment` from `V4`), `refund_requests.customer_id` is a UUID,
   `refund_requests.reviewed_by` references `users(id)`. A few JPA associations exist for
   read-only mapping (`Payment` → `User`, `Wallet`, `Biller`, `BillerService`; `Notification`
   → `User`, `Payment`, `MessageTemplate`; `FeeRule` → `BillerService`; `SettlementReport`
   → `Biller`); they have no cascade write and do not make the referencing module the owner.
5. **Reporting queries are explicit read-only exceptions.** `SupportService` (FR-20) reads
   `PaymentRepository`, `PaymentStatusTransitionRepository`, `LedgerEntryRepository`,
   `NotificationRepository`, `AuditLogRepository` and `UserRepository` to assemble one
   payment's full history. `ReconciliationService` (FR-26) reads `PaymentRepository` and
   `BillerRepository` to compare settlement records and writes only its own
   `settlement_reports`/`settlement_discrepancies`. These queries must not mutate the
   queried tables.
6. **Flyway owns schema; Hibernate validates only.** New schema changes append `V15+` in
   `src/main/resources/db/migration/`; merged migrations (`V1`–`V14`) are never edited.
   Changes to an owned table are reviewed with that table's owner. Seed data belongs to the
   owning module: `V5__seed_billers.sql` (catalog billers/services/input fields/fee rule
   types/config), `V10__seed_topup_net.sql` (catalog TopUpNet + config), `V2`/`V8`/`V11`
   seed `configuration_settings` keys.
7. **Secrets stay out of business tables.** `configuration_settings` stores business
   numbers/dates, never DB credentials, JWT secret or ElectroCo HMAC secret. Deployment
   settings live in `.env`/environment and `application.properties`
   (`ELECTROCO_API_VERSION`, `ELECTROCO_HMAC_SECRET`, `TOPUPNET_CALLBACK_URL`, etc.).

### 2.3 How a PayLink payment uses the shared database

This is the concrete transaction/data map for section 2.2's happy path and its failure
branches:

1. **Inquiry / prepare (payment).** `PaymentOrchestrator` uses `BillerCatalogService`
   (catalog reads), `FraudRuleChain` (reads customer/payment/config) and `FeeService`
   (reads `fee_rules` + `ConfigService`) to validate and compute amount/fee/total. It
   persists the payment (`payments`, `idempotency_keys`, `bill_inquiries`) in payment's
   own tables.
2. **Hold (payment → wallet).** Before the biller HTTP call, payment calls
   `WalletService.holdFunds`. Wallet locks the `wallets` row (`findByIdForUpdate`), verifies
   available balance, inserts the `holds` row (unique per `payment_id`) and immutable
   `ledger_entries` (`AVAILABLE` debit / `HELD` credit for the total), and `AuditRecorder`
   writes a `WALLET` audit row — all in the same transaction. Two concurrent spends from
   one wallet serialize on the row lock: one succeeds, the other gets
   `InsufficientFundsException`/rejection and no negative balance (hard case 4).
3. **Biller call (payment → biller integration, outside DB transaction).** The HTTP call to
   ElectroCo/AquaCo/TopUpNet happens after the hold commits; no wallet lock is held across
   the network call. ElectroCo 12-second delay yields `Unknown` (hard case 2); AquaCo error
   yields `Failed` and hold release (hard case 3); TopUpNet returns "accepted" and later
   calls back (hard case 6).
4. **Finalize (payment + wallet + fees + audit).** On completion, one short transaction
   updates payment status and `payment_status_transitions`, calls
   `WalletService.convertHold` (hold `CONVERTED` + moving held money to final charge),
   `recordFeeIncome` (`FEE_INCOME` ledger entry for platform), `AgentCommissionPolicy` →
   `creditCommission` (if agent) and `AuditRecorder`; `PaymentStatusChangeRecorder` also
   inserts the `payment_event_outbox` row atomically. On failure, `FailedPaymentRefund` /
   `WalletService.releaseHold` releases held funds with ledger entries and audit. On
   callback duplicate, idempotency/state checks ignore the second completion (hard case 6).
5. **Event delivery (payment outbox → notification).** After commit,
   `PaymentOutboxPublisher` reads `payment_event_outbox`, publishes
   `PaymentStatusChangedEvent` on the in-app `PaymentEventBus`; `PaymentNotificationListener`
   records a unique `payment_event_receipts` row `(event_id, consumer_name)`, reads user
   contact/payment references and inserts `notifications` for SMS/PUSH/EMAIL using active
   `message_templates`. Notification delivery retries use `notifications.status/retry_count`
   and never roll back the payment; provider failure is marked `UNDELIVERED` after three
   retries (hard case 5).
6. **Retry path (payment).** `RetryScheduler` finds `UNKNOWN` payments whose
   `next_retry_at` is due, `RetryCommand` re-queries the biller, and retry bookkeeping
   (`retry_attempts`, `next_retry_at`) remains on `payments`. It uses
   `WalletService.holdIdForPayment`/`HoldRepository` (documented read exception) to
   resolve/convert and never refunds an `Unknown` payment automatically.
7. **Refund path (payment → wallet → audit).** `RefundRequestService` creates a `PENDING`
   `refund_requests` row (partial unique index prevents a second pending request per
   payment). Support approval updates the request, calls
   `WalletService.refundPayment` (credits the customer's available balance with a `REFUND`
   ledger entry using payment's `amount + fee` total), records
   `COMPLETED → REFUNDED` in `payment_status_transitions` and outbox, refreshes the cached
   idempotency response, and writes audit rows by the support actor — all in one
   transaction. Rejection leaves the request as history without moving money and allows a
   later request.
8. **Reconciliation (reconciliation reads payment/catalog).** `ReconciliationService`
   compares a biller's uploaded settlement CSV (`SettlementCsvParser`) with PayLink
   payments for that biller/date, then writes `settlement_reports` and
   `settlement_discrepancies`. A settlement line for a `Failed` PayLink payment becomes a
   flagged discrepancy for support review (hard case 7); it does not mutate payment or
   wallet tables.

This map is why the money modules (payment + wallet + account/fees/audit/outbox) must stay
in one transactional database for Phase 1/2, while Notifications and Reconciliation have a
clean seam to run asynchronously/extracted services in Phase 2.

### 2.4 Explicit current exceptions to “only the owner writes its tables”

These cross-module accesses exist in the current code and are recorded so reviewers and the
individual discussion can see them; they are bounded exceptions, not general permission:

| Exception | Current code | Why it exists now | Migration path |
|---|---|---|---|
| Support updates account status | `SupportService.updateAccountStatus` calls `users.findById`, sets `account.setStatus(...)`, `users.save(account)` | FR-21 support block/unblock needs immediate status update; audit row written in same transaction | Add an account-module `AccountStatusService.block/unblock` (or method on an account service) and call it from support |
| Fraud velocity temporary block | `VelocityRule.check` sets `customer.setBlockedUntil(...)` and calls `customers.save(customer)` | FR-19 requires blocking the customer for configured minutes when >5 payments/60s; the block is checked by `BlockedAccountRule` | Expose a narrow account operation for setting temporary block, or introduce a fraud-owned `customer_blocks` table read by account/fraud |
| Event consumer receipt writes | `PaymentNotificationListener` and `PaymentRetrySchedulingConsumer` call `PaymentEventReceiptRepository.saveAndFlush(new PaymentEventReceipt(...))` | Receipt must commit in same consumer transaction as notification/scheduling side effects to make event redelivery idempotent (hard cases 5/6) | Expose `PaymentEventConsumption`/receipt API from payment module, or move receipt storage into shared outbox infrastructure |
| Read-only reporting joins | `SupportService` reads payment/ledger/notification/audit/user repositories; `ReconciliationService` reads payment/biller repositories | FR-20 support history and FR-26 settlement report need cross-module data today | Replace with reporting read models/events in Phase 2; keep read-only until then |
| Read-only entity navigations | `Payment` → `User`/`Wallet`/`Biller`/`BillerService`; `Notification` → `User`/`Payment`/`MessageTemplate`; `FeeRule` → `BillerService`; `SettlementReport` → `Biller` | Convenient response mapping and JPA joins; annotations are `FetchType.LAZY`, no cascade writes | Replace with DTO/ID reads if modules are extracted |

`RetryCommand`/`RetryScheduler` also inject `HoldRepository` for lookup even though
`WalletService` exposes `holdIdForPayment(paymentId)`-style access; this is a read-only
wallet query exception that can be narrowed to the interface.

### 2.5 Data integrity rules that make ownership safe

- **Money precision:** all monetary columns use exact SQL `NUMERIC`/`BigDecimal` (for
  example `NUMERIC(12,2)` for payment/wallet/hold amounts and fees), represented by
  `com.paylink.shared.money.Money` (scale 2, `HALF_UP`, same-currency checks). No
  `float`/`double` is used anywhere (section 2.6).
- **Wallet:** ledger entries are immutable/append-only (`LedgerEntry`); balances are sums
  of `AVAILABLE`/`HELD` credits minus debits; `WalletServiceImpl` locks the wallet row
  before checking/changing money; `holds.payment_id` is unique; a hold cannot be
  released/converted twice without checking status.
- **Payment:** `payments.idempotency_key` and `idempotency_keys.idempotency_key` are
  unique; state transitions are enforced by `PaymentState` classes and persisted in
  `payment_status_transitions`; `payments.retry_attempts`/`next_retry_at` persist retry
  plans; `payment_event_outbox` rows are published at most once logically and consumer
  receipts have unique `(event_id, consumer_name)`.
- **Refund:** `refund_requests` has `uq_refund_requests_pending_payment` (partial unique
  index on `status='PENDING'`), so rejected requests remain historical and a new request is
  allowed, while two concurrent pending requests cannot exist.
- **Audit:** append-only by construction (`AuditLog` has no setters, columns
  `updatable=false`, `@Immutable`, repository exposes save/find only); validation in
  `AuditRecorder` enforces `who`, `action`, `why` and length limits; `AuditLog` rows join
  the caller transaction.
- **Configuration:** `configuration_settings.setting_key` is the primary key; values are
  stored as text and parsed/validated by `ConfigService` (`getInt`, `getDecimal`,
  `getMoney`, etc.); missing/invalid keys fail fast rather than silently defaulting.
- **Foreign keys/constraints from migrations:** for example `holds.payment_id →
  payments(id)` (`V4`), `refund_requests.payment_id → payments(id)` and
  `reviewed_by → users(id)` (`V12`), `payment_event_receipts.event_id →
  payment_event_outbox(id)` (`V13`), unique payment/hold/idempotency constraints. These
  enforce referential integrity in the shared database and are the first thing to replace
  with service-level contracts if a module is extracted.

## 3. Options considered

### Option A — Separate database/schema per module now

Give each module its own PostgreSQL database (or schema with separate DB role and no
cross-schema joins), and communicate through HTTP/service APIs or events.

**Pros**

- Strongest possible ownership: account role cannot write `wallets`, wallet role cannot
  write `payments`; mistakes fail at the database.
- Natural path to independent deployment/scaling and Phase 2 service split.
- Forces explicit read models for support/reconciliation reporting.

**Cons**

- Breaks the single local ACID transaction PayLink relies on for hold + ledger +
  payment transition + idempotency + audit + outbox. The happy path and refund approval
  become distributed transactions/sagas with compensation and partial-failure states —
  exactly the hard cases 1, 4, 6 and FR-25 correctness/auditability the brief stresses.
- Requires multiple Datasources, distributed transaction or saga tooling, HTTP/event
  contracts, service discovery/broker, more Dockerfiles/CI jobs and more tests — high cost
  for a student team on a fixed deadline.
- Support history (FR-20) joins payment, ledger, notification and audit data; reconciliation
  (FR-26) needs payment/catalog data. Both would need new APIs or read models before they
  work; currently direct read-only queries are sufficient.
- Even the brief's modifiability goal (ElectroCo v2 only integration/config) does not
  require splitting the money core; a modular monolith already isolates it behind
  `BillerAdapter`.

**Why we avoided it for Phase 1/2:** correctness, audit atomicity and delivery cost. It is
the right end-state candidate only for Notifications and Reconciliation once their event
seams are extracted (see Phase 2 path below).

### Option B — One shared database with no enforced ownership

Keep one database and let any module inject any repository/entity.

**Pros**

- Fastest to write initially; no interface/ownership ceremony.
- Reporting joins are trivial.

**Cons**

- Module boundaries become cosmetic; the brief's six-module requirement is not truly met.
- A fee, refund or biller change can directly modify `payments`, `wallets` or
  `ledger_entries`; a bug bypassing `WalletServiceImpl` can create unbacked balances.
- Hard to prove in the ElectroCo v2 report that only Biller Integration/config changed if
  the core tables are freely shared.
- Extraction in Phase 2 would require untangling accidental writes/reads after the fact.

**Why we avoided it:** it fails modifiability, ownership and reviewability even though the
physical database is the same as the chosen option.

### Option C — One shared database with module ownership map and controlled interfaces (chosen)

Single PostgreSQL database/schema managed by Flyway, logical ownership per table, public
module interfaces for writes, documented read-only reporting exceptions, and an explicit
Phase 2 extraction path.

**Pros**

- Preserves local ACID transactions and row locking for wallet/payment/ledger/idempotency/
  audit/outbox; directly supports zero double charges/negative balances and 100% money
  audit coverage.
- Matches the current code and brief's module table; each table has a named owner and
  stable interface.
- Supports FR-20/FR-26 reporting immediately with read-only queries and keeps the option
  to replace them with read models/events later.
- Runtime config values (`configuration_settings`) and biller protocol details stay at
  their proper edges; ElectroCo v2 changes only `biller/electroco`, v2 mock endpoints and
  config/env switch.
- Reasonable local/CICD cost (`docker compose` with db/app/mock-billers, one Maven build,
  Flyway history, Testcontainers ITs).

**Cons**

- Ownership is convention/review-enforced on the shared schema, not by DB roles; the
  exception list must be reviewed each wave.
- Shared Flyway history couples schema deployment; a bad migration affects all modules.
- Shared database is a single availability/scaling unit; reporting queries can compete with
  payment traffic as data grows.
- Some cross-module JPA navigations and read-only reporting queries remain.

**Why we chose it:** it is the only option that preserves PayLink's money correctness and
still gives real module boundaries, a clean ElectroCo v2 change boundary and a practical
Phase 2 evolution seam at student-team cost.

### Comparison

| Criterion (PayLink) | A: DB/schema per module | B: Shared DB, no ownership | C: Shared DB + module ownership (chosen) |
|---|---|---|---|
| Hold + ledger + payment + idempotency + audit atomicity | Needs saga/distributed tx | Local but unprotected | Local ACID and reviewed ownership |
| Hard cases 1/4/6/7 and FR-25/FR-27 consistency | Hardest; compensation logic | Depends on discipline | Constraints + transactions + documented rules |
| Module boundaries / six-module requirement | Enforced by DB | Cosmetic | Interfaces + owner map + exceptions list |
| ElectroCo v2 / add-new-biller scope | Isolated but more contracts | Easy to leak into core tables | Adapter/Factory + config, core tables untouched |
| FR-20 / FR-26 reporting | Needs APIs/read models first | Trivial but unmanaged coupling | Read-only documented exceptions; Phase 2 read models |
| Local Compose/CI cost and deadline | High | Lowest | Low |
| Phase 2 Notification/Reconciliation extraction | Already split (over-built) | Hard to untangle | Outbox/event seam and per-table owner map |

## 4. Consequences

### Positive

- One local transaction covers holds, ledger movements, payment state, idempotency, outbox
  events and audit rows; crash/retry cannot leave a half-recorded money movement.
- Every table has an owner; a schema change has a clear reviewer, and tests can target
  module boundaries.
- Hard cases map naturally to data rules: unique idempotency keys (case 1/6), wallet row
  lock + ledger (case 4), `next_retry_at`/receipts (case 2), discrepancy rows (case 7),
  adapter/config isolation (case 8).
- ElectroCo v2 touches only `biller/electroco` v2 DTO/adapter/signer, `mock-billers`
  v2 endpoints/verifier and property/env switch; payment/wallet/fee/ledger classes stay
  unchanged.
- Support/reconciliation get cross-module data read-only without waiting for Phase 2
  services; the exception list makes their coupling visible.
- Notification/reconciliation extraction path is concrete because outbox/receipts and
  separate mock billers already exist.

### Negative and risks

- **Convention enforcement:** on a shared schema, nothing at DB level prevents a developer
  from writing another module's table; review and architecture tests/checklists must
  catch it.
- **Shared fate:** one Flyway migration failure or PostgreSQL outage affects all modules;
  one long transaction/wallet lock can slow unrelated payments.
- **Reporting drift:** read-only support/reconciliation joins may grow into unmanaged
  coupling and heavy queries on the payment database.
- **Extraction work later:** FKs and direct queries (`holds.payment_id`,
  `refund_requests.payment_id`, support history joins) must become service contracts/read
  models before a real split.
- **Retry/callback concurrency:** duplicate callback and retry paths rely on application
  state checks plus database constraints/receipts; missing a unique constraint or
  transaction boundary would be a correctness bug.

### Mitigations

- Keep one writer per owned table; use `WalletService`, `AuditRecorder`,
  `PaymentStatusChangeRecorder`, `FeeService`, `BillerCatalogService`, `ConfigService`.
- Keep the explicit exceptions current in this ADR; convert support block/unblock, fraud
  temporary block and receipt writes to owner interfaces in follow-up changes.
- Keep DB transactions short and never hold a wallet row lock across the biller HTTP call;
  use `@Transactional` only around DB work and rely on outbox for async side effects.
- Keep `wallet` row locking/unique constraints and refund partial unique index; add
  integration/concurrency tests for hard case 4 and duplicate callbacks (already covered
  by Testcontainers suites).
- Before extracting Notifications/Reconciliation, introduce schemas/roles or read models
  and replace direct reads with events/APIs; do not split payment/wallet/ledger/audit
  without a new ADR covering sagas/compensation and audit ordering.

## 5. Phase 2 evolution path (ties to ADR-0001 and ADR-0003)

The brief requires evolving at least **Notifications** and **Reconciliation** to an
event-driven or service-based style via a broker/event bus or equivalent split, running in
Docker Compose. Under this ADR's ownership model:

1. **Notifications first.** Keep the existing `payment_event_outbox` →
   publisher → `PaymentEventBus` consumer abstraction; ADR-0003 selects in-app event bus
   or external broker (for example RabbitMQ) and Compose topology. Notification owns its
   `notifications`/`message_templates` tables; it consumes `PaymentStatusChangedEvent` and
   writes receipts through an explicit contract. The payment module never waits for SMS
   delivery (hard case 5).
2. **Reconciliation next.** Keep `settlement_reports`/`settlement_discrepancies` owned by
   reconciliation. Replace direct `PaymentRepository` reads with a payment read model or
   event feed; move CSV processing/nightly report generation to its schedule/worker or
   service while keeping admin upload endpoints and report queries stable.
3. **Enforce ownership with schemas/roles/read models.** If modules become separate
   deployables/datasources, use separate schemas or databases with least-privilege roles;
   support history/admin daily totals (FR-20/FR-28 if added) consume projections rather
   than five-module joins.
4. **Keep the money core together.** `payments`, `wallets`, `holds`, `ledger_entries`,
   `account` identity/status, `fee_rules`/config and `audit_log` stay in the transactional
   core until measured performance or failure isolation justifies another ADR. A future
   split needs explicit saga/compensation, audit ordering and reconciliation design.

## 6. Follow-up decisions

- **ADR-0003 (Member B):** choose the message broker/event bus (or equivalent service
  split) for Phase 2 Notifications and Reconciliation; define delivery/idempotency/retry
  semantics and Docker Compose deployment.
- Replace the three write exceptions (support account status, fraud temporary block,
  event receipt) with owner-module interfaces before or during the first extraction.
- Add automated architecture checks or a PR checklist enforcing the ownership map and
  preventing new cross-module repository writes.
- Keep Flyway migration ownership/discipline and review any schema change that alters more
  than one module's tables.
- If load/scale targets demand it, measure against mock billers before considering a
  separate database/service for any money module.
