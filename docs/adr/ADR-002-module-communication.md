# ADR-002: How modules communicate

- **Status:** Accepted
- **Date:** 2026-12-17
- **Deciders:** PayLink backend team
- **Related:** ADR-001 (architecture style), ADR-003 (data ownership),
  `docs/architecture-overview.md`

## Context

PayLink is a modular monolith on Spring Boot: one deployable, several well-bounded
packages (`account`, `wallet`, `catalog`, `fees`, `fraud`, `biller`, `payment`,
`notification`, `support`) plus one separate small service, the mock-biller app, run
alongside it in Docker Compose.

Two kinds of communication happen in the system, and they have very different
requirements:

1. **The payment core path** (validate → fraud-check → fee → hold → biller call →
   status change). Here correctness is king: the **Correctness quality target**
   (0 double charges, 0 negative balances across 100 concurrent requests — brief §3.4)
   demands that a status change and the ledger/hold changes it implies are **atomic**.
2. **The reactions to a payment outcome** (SMS/push notification, re-query schedule
   for `Unknown` payments, refresh of the idempotency cache). Here *independence* is
   king: notification delivery may fail without the payment failing (FR-23 — "the
   payment itself remains Completed no matter what", hard case 5), and the
   **Resilience quality target** demands a slow or down consumer never blocks
   payments to healthy billers.

The question: which communication mechanism(s) do the modules use for each kind?

## Decision drivers

> Labels: `QA*` refers to our Phase-1 NFR numbering (QA1 correctness, QA2 performance,
> QA3 latency, QA4 resilience, QA5 modifiability, QA6 auditability, QA7 testability).
> `FR-*` numbering follows the **official brief** (§3.2).

- **Atomicity:** a payment status change must never commit without the ledger/hold
  changes it implies (QA1 — correctness).
- **Delivery guarantee:** a completed payment must eventually produce its
  notification and retry schedule even if the app crashes mid-flow (FR-22, FR-23).
- **Failure isolation:** a failing consumer must not fail the payment or block other
  consumers (QA4).
- **Idempotency:** redelivery is inevitable in any async mechanism; consumers must
  tolerate it (FR-10 culture: never process twice).
- **Team size & ops budget:** four students, one `docker-compose.yml`. Every extra
  piece of infrastructure must earn its keep.
- **Performance:** sustained 100 payments/s locally (QA2, "Could" priority).
- **Modifiability:** adding a biller or a consumer must touch ≤ 2 places (QA5).

## Considered options

### Option A — Direct synchronous method calls for everything

Every module calls every other module through interfaces in the same process; side
effects (SMS, retry scheduling) are invoked inline by `PaymentOrchestrator` after the
status change commits.

| Trade-off | Assessment |
|---|---|
| ✅ Atomicity | Trivial — one transaction, no coordination |
| ✅ Simplicity | No new concepts, easiest to debug (a stack trace shows everything) |
| ✅ Performance | No serialization, no polling — fastest possible |
| ❌ Coupling | Orchestrator must know and construct every side effect; adding one edits the orchestrator (QA5 erosion) |
| ❌ Failure isolation | An SMS-provider outage inside the payment call chain fails or slows the payment — violates FR-23 and QA4 |
| ❌ Durability | Crash between "Completed" and "SMS sent" loses the notification forever |
| ❌ Evolution | Nothing to swap out later; a broker adoption later would be a rewrite of call sites |

### Option B — Sync calls for the core path + transactional outbox and in-process event bus for reactions *(chosen)*

The orchestrator keeps direct, in-transaction calls to `WalletService`, `FeeService`,
`FraudRuleChain`, `BillerCatalogService`, and the adapters — they participate in the
same database transaction, which is exactly what the correctness requirement wants.
Side effects take the event route: `PaymentStatusChangeRecorder` writes a
`PaymentOutboxEntry` **in the same transaction** as the status change; a scheduled
`PaymentOutboxPublisher` (1 s poll) hands each committed entry to the in-process
`PaymentEventBus`, which fans out to every `PaymentEventConsumer`
(`PaymentNotificationListener`, `PaymentRetrySchedulingConsumer`). Consumers record a
`PaymentEventReceipt` before acting, so redelivery is skipped, and failed deliveries
stay in the outbox with `attempt_count` + `last_error`.

| Trade-off | Assessment |
|---|---|
| ✅ Atomicity | Core path unchanged — one transaction |
| ✅ Durability | Event committed with the payment; crash before delivery loses nothing |
| ✅ Failure isolation | Consumer exceptions are collected (`PaymentEventDeliveryException` with suppressed causes) and the entry is retried; the payment never notices (QA4, FR-23) |
| ✅ Idempotency | Per-consumer receipts (`existsByEventIdAndConsumerName`) make at-least-once delivery safe |
| ✅ Modifiability | New side effect = 1 new `PaymentEventConsumer` bean, orchestrator untouched (QA5) |
| ✅ Ops cost | Zero new infrastructure — plain Spring scheduling over the existing DB |
| ✅ Broker-ready | The bus is the *only* delivery mechanism; consumers are already idempotent, so swapping the bus for RabbitMQ later is a contained change |
| ❌ Latency | Side effects lag up to ~1 s behind the payment (poll interval) — acceptable: FR-22 has no latency SLA |
| ❌ Delivery is in-process | An app crash right after commit delays delivery until restart; the event survives, the delay is bounded only by restart time |
| ❌ No cross-process fan-out | True service separation (separate containers) still needs a broker or HTTP — deferred deliberately |
| ❌ Two mechanisms to learn | Developers must know which calls are transactional and which are event-driven; documented in the communication matrix below |

### Option C — External message broker (RabbitMQ/Kafka) between split services now

`payment` publishes `PaymentStatusChanged` to RabbitMQ; separate `notification` and
`reconciliation` services in Docker Compose consume it.

| Trade-off | Assessment |
|---|---|
| ✅ Failure isolation | Best possible: broker persists, consumers scale and crash independently |
| ✅ True service boundaries | Matches the target architecture for the notification/reconciliation split |
| ✅ Cross-process durability | Restart of any service loses nothing |
| ❌ Cost now | New broker container, connection management, exchange/queue topology, DLQ policy, consumer ack semantics — a large ops+learning tax for a 4-person team mid-project |
| ❌ Two-phase reality | Publishing to a broker is not atomic with the DB write — we would need the *same transactional outbox anyway* to bridge it, doubling the machinery on day one |
| ❌ Test friction | QA2/QA7 test runs gain broker dependencies; Testcontainers helps but slows the suite |
| ❌ Premature scaling | The load (100 payments/s local, QA2 "Could") does not require it yet |

### Option D — Synchronous HTTP between split services

Same split as C, but the orchestrator calls `notification`/`reconciliation` over REST.

| Trade-off | Assessment |
|---|---|
| ✅ Simple to reason about per call | One request/response at a time |
| ❌ Temporal coupling | Notification service down = payment flow degraded (QA4 violation) |
| ❌ No delivery guarantee | A lost HTTP call after a committed payment is gone forever unless we build a retry queue — at which point we have reinvented the outbox, badly |
| ❌ Highest latency cost | One network hop per side effect on the payment path |

## Decision

**Option B.** The payment core keeps synchronous, in-transaction calls; all outcome
reactions flow through the transactional outbox and the in-process `PaymentEventBus`,
with per-consumer receipts for idempotency. This is already implemented and tested
(coverage of outbox delivery and recovery on `feature/payment-event-outbox`).

**Evolution path (deliberate):** the bus/consumer contract is designed to make
Option C a swap, not a rewrite:

- Consumers are already idempotent (receipts) → safe under at-least-once broker delivery.
- `PaymentEventBus` is the single choke point that touches delivery — replacing its
  `publish()` with a RabbitMQ template (or running the same consumers against a queue)
  changes one component.
- When Notifications and Reconciliation move to their own compose services, the outbox
  publisher becomes the broker producer and the services become broker consumers; the
  event payload (`PaymentStatusChangedEvent`) is already serialized JSON with a stable
  schema.

## Communication matrix (as implemented)

| From → To | Mechanism | Sync/Async | Failure behavior |
|---|---|---|---|
| `PaymentController` → `PaymentOrchestrator` | direct call | sync | exception → mapped HTTP error |
| Orchestrator → `BillerCatalogService` | direct call, read-only | sync, in-TX | payment fails fast |
| Orchestrator → `FraudRuleChain` | direct call (rules chain) | sync, in-TX | REJECT → payment rejected + audit row |
| Orchestrator → `FeeService` (→ strategies, `PromotionPolicy`, config) | direct call | sync, in-TX | payment fails fast |
| Orchestrator → `WalletService` (hold / convert / release) | direct call | sync, in-TX | rolls back the whole payment transaction |
| Orchestrator → `BillerAdapterFactory` → adapter → mock biller | HTTP via `RestClient` (10 s timeout) | sync, in-TX | timeout/5xx → `Unknown` or `Failed` per protocol mapping |
| Orchestrator → `PaymentStatusChangeRecorder` → outbox row | **event write, same TX** | async (deferred) | row survives; publisher retries |
| `PaymentOutboxPublisher` → `PaymentEventBus` | in-process, scheduled | async | entry kept, `attempt_count++`, `last_error` set |
| `PaymentEventBus` → each `PaymentEventConsumer` | in-process fan-out | async | failures collected per consumer; other consumers unaffected |
| Consumers → `PaymentEventReceiptRepository` | direct call | sync | receipt-first ⇒ redelivery is a no-op |
| TopUpNet biller → `TopUpNetCallbackController` | inbound HTTP callback | async | duplicate callback deduplicated; idempotent handling |
| Support service → orchestrator/wallet | direct call | sync | access-denied / not-found mapped errors |

## Consequences

**Positive**

- The correctness-critical path stays one transaction — the strongest possible answer
  to QA1.
- Side effects are durable, isolated, and idempotent with zero new infrastructure.
- The seam for a broker adoption is a single interface (`PaymentEventBus`) and an
  already-idempotent consumer contract.

**Negative / accepted risks**

- Up to ~1 s delay on notifications and retry scheduling (configurable via
  `paylink.outbox.poll-ms`).
- Delivery depends on this process being alive; long outages delay (never lose) side
  effects.
- Two mental models (transactional calls vs. events) — mitigated by the communication
  matrix above and the architecture overview doc.

**Compliance check (how we verify)**

- Integration tests cover outbox delivery and crash recovery (`931eb5d`).
- Duplicate-delivery tests assert each consumer processes an event at most once.
- A CI/architecture test or code-review rule should keep the rule "adapters and
  orchestrator collaborators are called synchronously inside the payment transaction;
  everything else listens on the bus."

*Last updated: 2026-12-17.*
