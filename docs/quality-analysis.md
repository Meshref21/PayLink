# Quality Analysis — One Page

Companion to the ADRs (`docs/adr/`): what the chosen architecture
(**modular monolith, transactional outbox, adapter-based biller integrations**)
means for the three qualities the brief asks us to analyse.

## Performance (QA2 target: 100 payments/s for 60 s)

**Where the time goes in one payment:** HTTP → fraud chain (in-memory config) →
fee lookup (one indexed read) → wallet hold (row lock + 2 ledger inserts) →
biller HTTP call → payment update + outbox insert (same transaction) → commit.

**Design decisions that help**

- The fraud chain, fee rules and limits are read from memory/config, not extra
  queries per payment.
- Ledger writes are append-only inserts — no read-modify-write on balances.
- The outbox is written in the same transaction, so no two-phase commit.
- Biller HTTP calls run on a pooled client with a 10 s timeout; the mock billers
  answer in microseconds.

**Measured evidence**

- `PaymentPerformanceIT` (gated: run with `-Dtest=PaymentPerformanceIT -Dpaylink.perf=true`)
  drives concurrent payments through the full HTTP stack against Testcontainers
  PostgreSQL and the in-test biller stub, and asserts **≥ 100 payments/s**.
  - *measured on the demo laptop (2026-12-18): **142 payments/s** — 6,000/6,000
    payments COMPLETED, 0 failed, 42.2 s elapsed (12 threads over 10 wallets),
    against the ElectroCo stub. Target ≥ 100/s: **passed**.*

**Known limits:** a single PostgreSQL instance caps write throughput; the
extraction path (ADR-0003) exists for when that matters.

## Availability

**What keeps the system up**

- Stateless app + Docker Compose restart policies (`restart: unless-stopped`
  on the stack), health endpoint wired into the CI deploy job with an
  automatic redeploy of the previous commit on failure (`docs/deployment.md`).
- Biller outages are isolated per adapter (QA4): a slow or down biller times
  out into `Unknown` without blocking other billers — covered by
  `PaymentOrchestratorResilienceTest`.
- The transactional outbox (ADR-0003) means a crash between "payment complete"
  and "notify user" loses nothing: the event is delivered on restart.

**Honest limits**

- One app instance: availability = laptop/runner availability. The managed
  path in `docs/deployment.md` is the answer when uptime matters.
- The database is a single volume — backups are manual in compose (managed
  DB solves it, see deployment comparison).

## Modifiability (QA5 target: adding a biller touches only the integration)

**Evidence**

- Adding a biller = one adapter class registered under its code + catalog rows.
  Nothing else changes — proven end-to-end by
  `NewBillerIntegrationHardCaseIT` (hard case 8): a `TESTCO` adapter bean plus
  four catalog rows, and a full payment flows through the untouched
  orchestrator.
- The ElectroCo v2 change request (field renames, pounds → piasters, signed
  requests) was absorbed inside `biller/electroco/` only — see
  `docs/electroco-v2-report.md`.
- Fee rules and limits are data (`configuration_settings`), editable at
  runtime without redeploy (FR-24); the admin console exposes them.

**Known limits:** new *kinds* of fees or new *roles* still touch shared
modules — the cost of the modular-monolith stage, accepted in ADR-0001 and
revisited in the ADR-0003 extraction path.
