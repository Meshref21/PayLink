# PayLink — Architecture Overview

> How the backend is organized: what each module does, why it exists, who calls whom,
> and how a payment flows end-to-end. Send this to new teammates before their first PR.
>
> *(Mermaid diagrams render directly on GitHub and in IntelliJ's Markdown preview.)*

---

## 1. The modules — what, why

| Module | What it does | Why it exists |
|---|---|---|
| **`account`** | `User` + `Customer` / `Agent` / `Admin` / `SupportEmployee` (JOINED inheritance), register & login via `AuthService` + `JwtService`, `SecurityConfig` | Every request must know *who* is calling and what they're allowed to do |
| **`wallet`** | `Wallet`, `LedgerEntry` (append-only), `Hold`, `WalletServiceImpl` | Balances are **computed as the sum of ledger entries**, never stored on the wallet; `Hold` reserves money before the biller is called (FR-9) |
| **`catalog`** | `Biller`, `BillerService`, `InputField`, `BillerCatalogService` | Admin CRUD for billers & services (FR-6); customer-facing list with each biller's required input fields (FR-7) |
| **`fees`** | `FeeStrategy` interface + `FixedFee` / `PercentageFee` / `TieredFee` implementations, `FeeService`, `PromotionPolicy` | Strategy pattern: the implementation is picked per `FeeRule` row in the DB; amounts come from `configuration_settings` (FR-24); an active promotion window zeroes the fee (FR-16.2) |
| **`fraud`** | `FraudRuleChain` runs `BlockedAccountRule`, `SinglePaymentLimitRule`, `DailyLimitRule`, `VelocityRule` **in order, first REJECT wins** | Gate before any money moves (FR-18/19). Rules only *decide* — the orchestrator acts; rejects are audited |
| **`biller`** | `BillerAdapter` interface (`inquire` / `pay` / `queryStatus`), `BillerAdapterFactory` (bean name = biller code), `ElectroCoAdapter`, `TopUpNetAdapter` + callback controller | Adapter pattern: isolates each vendor's protocol. Adding a biller = 1 adapter class + 1 catalog row, nothing else changes (QA5) |
| **`payment`** | `PaymentOrchestrator`, the state classes (`Initiated`, `FundsHeld`, `SentToBiller`, `Completed`, `Failed`, `Refunded`, `Rejected`, `Unknown`), idempotency cache | The heart: coordinates catalog, fees, fraud, wallet, adapters. **State classes make illegal transitions impossible** (FR-11) |
| **payment events** | `PaymentOutboxEntry` → `PaymentOutboxPublisher` (scheduled) → `PaymentEventBus` → consumers with `PaymentEventReceipt` dedup | **Transactional outbox**: status change + its side effects are committed atomically; delivery retries until every consumer succeeds |
| **`notification`** | `Notification`, `MessageTemplate`, `NotificationDeliveryService`, `LoggingNotificationGateway` | SMS/push on completion & failure (FR-22); up to 3 retries, then UNDELIVERED — payment stays Completed regardless (FR-23) |
| **`support`** | `SupportController` / `SupportService` | Search a payment + full history by reference (FR-20); block/unblock customer & agent accounts (FR-21) |
| **cross-cutting** | `AuditRecorder` → `audit_log` (append-only), `ConfigService` → `configuration_settings`, `shared.money.Money`, `ApiExceptionHandler` | Full traceability of every money move and admin action (QA6 / FR-25); fees & limits changeable without redeploy |

### The one link people get wrong: entities ↔ adapters

The catalog table `billers` holds **business** data (`code`, `name`, `active`, its services
and required input fields). The adapter holds **protocol** data (URLs, DTOs, error mapping).
They never reference each other — the join point is the **biller code string**:

- `billers.code = 'ELECTROCO'` in the DB
- `@Component("ELECTROCO")` on the adapter → Spring injects `Map<String, BillerAdapter>`
  keyed by bean name into `BillerAdapterFactory`
- Orchestrator calls `factory.getAdapter(biller)` → looks up the normalized code

Consequences:

1. **Bean name must equal the biller code** (normalized: trimmed + uppercase).
2. **Seed data codes must match adapter bean names**, or the factory throws
   `No adapter configured for biller …`.
3. **`active` is checked by the orchestrator, not the factory/adapter** — disabling a biller
   blocks new payments but in-flight ones finish (FR-6).
4. `input_fields.name` values are the **shared vocabulary** with adapters
   (`meterNumber`, `accountNumber`, `phoneNumber`, `lineId`). The orchestrator validates
   user input against them; the adapter only consumes the already-validated
   `BillerRequest.inputFields()` map — it never reads catalog tables.

---

## 2. Component map — who uses who

```mermaid
flowchart LR
    subgraph People
        AUTH[account: Auth / JWT] --> ORCH
    end

    subgraph Money
        WS[WalletService] --> LED[(ledger_entries — append-only)]
        WS --> HOLD[(holds)]
    end

    subgraph Catalog and Fees
        CAT[catalog: billers / services / input fields]
        FEES[FeeService → Fixed / Percentage / Tiered]
        PROMO[PromotionPolicy] --> FEES
        CFG[(configuration_settings)] --> FEES
        CFG --> FRAUD
    end

    subgraph Guards
        FRAUD[FraudRuleChain: velocity / limits / blocklist] --> AUD[AuditRecorder → audit_log]
    end

    subgraph Payment core
        ORCH[PaymentOrchestrator]
        ORCH --> CAT
        ORCH --> FEES
        ORCH --> FRAUD
        ORCH --> WS
        ORCH --> STATE[State classes: Initiated → FundsHeld → SentToBiller → Completed / Failed / Unknown → …]
        ORCH --> IDEM[(idempotency cache)]
        ORCH --> AUD
        ORCH --> OUT[(payment_event_outbox)]
    end

    subgraph Billers
        FACTORY[BillerAdapterFactory: biller code → adapter bean] --> AD1[ElectroCoAdapter]
        FACTORY --> AD2[TopUpNetAdapter]
        AD1 --> MOCK[(mock-biller app: healthy / slow / refuse / timeout)]
        AD2 --> MOCK
        ORCH --> FACTORY
        CB[TopUpNetCallbackController] --> ORCH
    end

    subgraph Event fan-out
        OUT --> PUB[OutboxPublisher — scheduled every 1s]
        PUB --> BUS[PaymentEventBus]
        BUS --> NOTIF[NotificationListener → SMS / push + retries]
        BUS --> RETRY[RetrySchedulingConsumer → RetryScheduler re-queries Unknown ×3]
        BUS --> OUTC[OutcomeRecorder refreshes idempotency cache]
        NOTIF --> REC[(event receipts — never process twice)]
        RETRY --> REC
    end

    subgraph Humans in the loop
        SUP[SupportService: search / block-unblock] --> ORCH
        RR[RefundRequest: customer asks → support approves] --> WS
    end
```

---

## 3. Payment flow — request to outcome

```mermaid
sequenceDiagram
    autonumber
    actor U as Customer / Agent
    participant PC as PaymentController
    participant ORCH as PaymentOrchestrator
    participant FRC as FraudRuleChain
    participant FEE as FeeService (Strategy)
    participant WS as WalletService
    participant ST as PaymentState machine
    participant OUT as Outbox writer
    participant AD as BillerAdapter (via Factory)
    participant MOCK as Mock biller app
    participant PUB as OutboxPublisher (every 1s)
    participant BUS as PaymentEventBus
    participant N as NotificationListener
    participant R as RetryScheduler
    participant CB as TopUpNetCallback

    Note over U,PC: One-time setup: register → login (JWT) → top-up wallet
    U->>PC: POST /payments/inquire (biller, service, inputs, Idempotency-Key)
    PC->>ORCH: inquire()
    ORCH->>ORCH: load Biller + BillerService + InputFields (catalog)
    ORCH->>ORCH: validate inputs vs InputFields (required, pattern)
    ORCH->>FEE: fee for service + amount
    FEE-->>ORCH: fee (0.00 if promotion window active)
    ORCH-->>U: principal + fee + total (no money moved — FR-8)

    U->>PC: POST /payments (Idempotency-Key)
    PC->>ORCH: pay()
    ORCH->>ORCH: same Idempotency-Key? return cached result (FR-10)
    ORCH->>FRC: check(payment)
    FRC-->>ORCH: pass | REJECT (velocity / limits / blocklist + audit row)
    ORCH->>FEE: fee for service + amount
    ORCH->>ST: state.holdFunds()
    ORCH->>WS: place hold (AVAILABLE → HELD, ledger entries)
    ST-->>ORCH: FUNDS_HELD + transition row recorded
    ORCH->>OUT: write PaymentStatusChangedEvent (same transaction)

    ORCH->>ST: state.sendToBiller()
    ORCH->>AD: adapterFactory.get(biller.code) → inquire + pay
    alt biller answers fast (ElectroCo)
        AD->>MOCK: REST call (10s timeout)
        MOCK-->>AD: confirmed
        AD-->>ORCH: BillerResponse OK
        ORCH->>ST: state.complete() → COMPLETED
        ORCH->>WS: hold converts to final charge (COMMISSION if agent)
        ORCH->>OUT: write COMPLETED event (same transaction)
    else biller slow / down
        AD-->>ORCH: timeout / 5xx
        ORCH->>ST: state.markUnknown() → UNKNOWN (funds stay held)
        ORCH->>OUT: write UNKNOWN event
    else biller refuses
        AD-->>ORCH: rejected
        ORCH->>ST: state.fail() → FAILED → REFUNDED (hold released, REFUND ledger)
        ORCH->>OUT: write FAILED/REFUNDED event
    end

    Note over PUB,BUS: background loop — the drawer gets emptied
    loop every 1s until published
        PUB->>OUT: read unpublished events
        PUB->>BUS: publish(event)
        BUS->>N: notify SMS/push (receipt = never twice)
        BUS->>R: if UNKNOWN → schedule re-query at 1 / 5 / 15 min
        BUS->>BUS: OutcomeRecorder refreshes idempotency cache
        PUB->>OUT: mark published_at (or keep for retry with attempt_count + last_error)
    end

    opt Unknown payment — async biller (TopUpNet)
        CB->>ORCH: callback success / failure (deduplicated)
        ORCH->>ST: complete() or fail() → event into outbox again
    end
    R->>AD: re-query scheduled payments until attempts exhausted

    opt later — customer wants money back (FR-27)
        U->>PC: request refund on COMPLETED payment
        PC->>ORCH: support approves → COMPLETED → REFUNDED
        ORCH->>WS: REFUND ledger entry credits wallet + audit row
    end
```

### Why the outbox exists

A completed payment must *also* send an SMS and maybe schedule a re-query. If the app
crashed between "mark Completed" and "send SMS", the SMS would be lost forever. The
transactional outbox removes that window:

1. The `PaymentStatusChangedEvent` row is written **inside the same DB transaction**
   as the status change — either both happen or neither does.
2. A scheduled publisher reads unpublished rows every second and pushes them through
   the `PaymentEventBus` to **every** consumer.
3. Each consumer records a `PaymentEventReceipt` **before** acting, so a redelivered
   event is skipped, never processed twice.
4. Failed deliveries stay in the outbox with `attempt_count` and `last_error` and are
   retried on the next tick — a crash never loses a side effect.

---

## 4. The same thing, explained simply

Imagine PayLink is a **little shop that pays your bills for you**.

- **Your money is a story in a notebook.** You have a piggy bank (`wallet`), but the *real*
  answer to "how much do I have?" is the notebook (`ledger_entries`) where **every coin
  that moves gets one line, and lines are never erased**. If the piggy bank and the
  notebook disagree, the notebook wins.
- **Before we call the bill lady, your coins go in a locked pocket** (`hold`). If she says
  "thanks!" → the pocket opens and the coins are gone for real. If she says "nope!" →
  the pocket opens and the coins go **back**. Your money is never lost while we wait.
- **A strict teacher checks you first** (`fraud rules`): "Too much money today? Sending
  too fast, little robot? Are you on the naughty list?" If she says no, we stop *before*
  touching your coins.
- **The sticker price** (`fees`) is a tiny extra cost. A different helper decides the price
  depending on what you're buying — "always 2.50", "a tiny slice", or "more when it's
  big". Grown-ups can even declare "this week it's free!" (promotion).
- **Each bill company speaks a different language**, so we have **translators** (`adapters`).
  Our shop says the same sentence to every translator, and the translator talks to the
  company. We even built **pretend companies** (the mock app) that can pretend to be
  *slow* or *grumpy* on purpose, so we can practice safely.
- **Every time your payment changes its mood** (waiting → paid → failed), we drop a
  little note in a special drawer (`outbox`). Helpers who live at the shop **check the
  drawer every second** and do the jobs on the notes: *tell your phone* (notification),
  *ask the bill lady again if she never answered* (retry), *refresh the magic-word
  answer*. If a helper drops a note, **the note is still in the drawer** — he just tries
  again. And each helper keeps a checklist (`receipts`) so nobody does the same job twice.
- **The magic word** (`Idempotency-Key`): say the same magic word twice and you don't pay
  twice — you just hear the same answer again.
- **Sometimes the bill lady doesn't pick up the phone.** We don't panic and we don't take
  your money back — we mark it "hmm?" (`Unknown`) and call again after 1, then 5, then
  15 minutes. If she *still* doesn't answer, the coins stay in the locked pocket and a
  grown-up looks at it.
- **If something went wrong and you want your coins back** (`refund`), you ask at the
  counter; the office grown-up (support) checks the story in the notebook and decides.
- **Every single thing anyone does — even the strict teacher — is written in the
  forever-book** (`audit log`) that nobody may tear pages from.

---

## 5. Quick FR → module cheat sheet

> Numbering follows the **official student brief** (section 3.2). Note: our Phase-1
> internal doc (`docs/requriments.md`) used a shifted numbering — the brief wins.

| Requirement (per brief) | Where it lives |
|---|---|
| FR-1 register (basic) / FR-2 verified tier | `account` |
| FR-3 balance (available + held) & history | `wallet` (available vs held buckets) |
| FR-4 top-up | `wallet` (`WalletService.topUp`) |
| FR-5 ledger-based balances | `wallet` (`LedgerEntry`, append-only) |
| FR-6/7 biller admin & customer list | `catalog` |
| FR-8 inquiry: amount + fee + total before paying | `payment` (`BillInquiry`) + `fees` |
| FR-9 pay a bill from the wallet | `payment` orchestrator end-to-end |
| FR-10 idempotency | `payment` (`IdempotencyRecord`, `PaymentOutcomeRecorder`) |
| FR-11 life cycle, no other transitions | `payment` state classes + `IllegalPaymentTransitionException` |
| FR-12 hold before biller call, release on failure | `wallet` (`Hold`) + `payment` state machine |
| FR-13 timeout → Unknown, re-queried by retry rules | `payment` (`RetryScheduler`, 1/5/15 min, max 3 — config) |
| FR-14 TopUpNet callbacks, duplicates ignored | `payment` (`TopUpNetCallbackController`, dedup) |
| FR-15 ≥3 billers, different formats (NetCo optional) | `biller` adapters + mock-biller app |
| FR-16 fees & promotion | `fees` (Strategy + `PromotionPolicy`) |
| FR-17 agent commission (Should) | `payment` (`AgentCommissionPolicy`) → ledger `COMMISSION` |
| FR-18/19 limits & velocity | `fraud` rules + `configuration_settings` |
| FR-20/21 support search & block/unblock | `support` |
| FR-22/23 notifications + retries | `notification` |
| FR-24 dynamic config | `ConfigService` / `configuration_settings` |
| FR-25 audit trail | `AuditRecorder` / `audit_log` |
| FR-26 daily reconciliation from settlement file | `payment` (settlement tables) + `Unknown → Failed` rule |
| FR-27 refund request → support approval | `payment` (`RefundRequestService`) |
| FR-28 admin daily totals report | `payment` (daily report from ledger/payments) |

Hard-case mapping (brief §2.7, one automated test each): #1 duplicate request →
FR-10 · #2 slow ElectroCo → FR-13 · #3 AquaCo refuses → FR-12/FR-22 · #4 concurrent
payments → Correctness quality target · #5 SMS down → FR-22/FR-23 · #6 double
callback → FR-14 · #7 settlement mismatch → FR-26 · #8 new biller → QA5 modifiability.

---

*Last updated: 2026-12-17 (branch `feature/payment-event-outbox`).*
