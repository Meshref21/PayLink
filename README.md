# 🏦 PayLink

**One wallet for all your bills — pay electricity, water, mobile and internet in seconds.**

[![CI](https://github.com/Meshref21/PayLink/actions/workflows/ci.yml/badge.svg)](https://github.com/Meshref21/PayLink/actions/workflows/ci.yml)
[![GitHub](https://img.shields.io/badge/GitHub-Meshref21%2FPayLink-181717?style=flat-square&logo=github&logoColor=white)](https://github.com/Meshref21/PayLink)
[![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.0-6DB33F?style=flat-square&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?style=flat-square&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=flat-square&logo=docker&logoColor=white)](https://docs.docker.com/compose/)

<br>

## 📌 What is PayLink?

PayLink is a bill-payment wallet built for Egypt. You put money into your wallet once, then pay any supported bill from it: electricity, water, mobile top-up or internet. Every payment gives you a receipt, and your balance always adds up to the piaster.

It is safe by design. If your connection drops and you tap "Pay" twice, you are charged once. If a biller goes silent, your money stays reserved instead of disappearing. If something goes wrong, support can refund you and every action is written to an audit trail.

| 👤 You are… | 🎯 What you can do |
|---|---|
| **Customer** | Create a wallet, top it up, look up a bill, pay it, request a refund |
| **Agent** | Pay bills for customers and earn a share of the fee |
| **Support** | Find payments, block or unblock accounts, approve or reject refunds |
| **Admin** | Manage billers, services, fees and limits, and read daily and reconciliation reports |

<br>

## 🧰 Tech stack

| Layer | What we use | Why it matters to you |
|---|---|---|
| **Language** | Java 21 | Modern, fast and long-term supported |
| **Framework** | Spring Boot 3.5.0 | Web, validation, security, scheduling and health checks in one app |
| **Database** | PostgreSQL 16 | Reliable storage for money and history |
| **Schema** | Flyway V1–V15 | The database builds itself on first start |
| **Security** | Spring Security + HS256 JWT | You log in once and get a token for every request |
| **API docs** | springdoc OpenAPI 3 + Swagger UI | A clickable page listing every endpoint |
| **Money** | `BigDecimal` `Money` type, EGP, 2 decimals | No rounding surprises, no `float` errors |
| **Testing** | JUnit 5, MockMvc, Testcontainers, JaCoCo, Checkstyle | Real PostgreSQL tests and a 70% coverage gate |
| **Mock billers** | Separate Spring Boot 3.5.0 app | Practice against realistic billers with injectable faults |
| **Delivery** | Docker Compose, GitHub Actions | One command to run, automatic checks on every push |

<br>

## 🚀 How to get started

### ✅ Before you start

| Tool | Why you need it | Check it with |
|---|---|---|
| **Docker + Compose** | Runs the app, database and mock billers | `docker compose version` |
| **openssl** | Generates your login secret | `openssl version` |
| **curl + jq** *(optional)* | Follows the "Try it" walkthrough | `curl --version`, `jq --version` |
| **JDK 21 + Maven** *(optional)* | Runs tests outside Docker | `java -version`, `mvn -version` |

### 1️⃣ Create your settings file

Copy the example file and generate a secret for login tokens:

```bash
cp .env.example .env && sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 32)|" .env
```

> ⚠️ This step is **required**. `.env.example` ships with an empty `JWT_SECRET`, and Compose refuses to start without it. These are demo values only — never commit `.env`.

### 2️⃣ Start everything

```bash
docker compose up --build
```

The first run creates the database, applies all 15 migrations and seeds the demo staff accounts. Give it a minute, then open the links below.

| 🧩 Service | 🌐 Address | What you get |
|---|---|---|
| 🟢 **App and web UI** | `http://localhost:8081` | Customer, admin and support pages |
| 📘 **Swagger UI** | `http://localhost:8081/swagger-ui.html` | Try every endpoint in the browser |
| ❤️ **Health** | `http://localhost:8081/actuator/health` | `{"status":"UP"}` when ready |
| 🧪 **Mock billers** | `http://localhost:8082` | Fake ElectroCo, AquaCo and TopUpNet |

### 3️⃣ Stop when you are done

| Command | What it does |
|---|---|
| `docker compose down` | Stops everything, **keeps** your data |
| `docker compose down -v` | Stops everything and **deletes** the database |

<br>

## 🔑 Demo accounts

Staff accounts are seeded on first start. They have **no wallet** — they are for the admin and support screens.

| Role | 📱 Phone | 🔒 Password | Can open |
|---|---|---|---|
| **Admin** | `01000000000` | `ChangeMe-Admin-2026` | Billers, services, fees, limits, reports |
| **Support** | `01000000001` | `ChangeMe-Support-2026` | Payments, accounts, refund requests |

Customers register with `/auth/register`; agents register with `/auth/register/agent`.

<br>

## 📚 API docs

Swagger UI lives at `/swagger-ui.html`, the raw spec at `/v3/api-docs` and `/v3/api-docs.yaml`, and the checked-in copy is `docs/api/openapi.yaml`. `requests.http` is a ready-to-run collection if you use VS Code or IntelliJ.

Send your token on every protected call: `Authorization: Bearer <token>`.

| 🎯 What you want to do | 🔌 Endpoint | 👤 Who |
|---|---|---|
| Check the system is alive | `GET /actuator/health` | Anyone |
| Create a customer / agent | `POST /auth/register`, `POST /auth/register/agent` | Anyone |
| Log in and get a token | `POST /auth/login` | Anyone |
| See balance, add money, read history | `GET /wallet/balance`, `POST /wallet/topup`, `GET /wallet/transactions` | Customer, agent |
| Browse billers and services | `GET /api/billers`, `GET /api/billers/{id}/services` | Signed-in user |
| Look up a bill | `POST /api/payments/inquire` | Signed-in user |
| Pay a bill | `POST /api/payments` | Signed-in user |
| Ask for a refund, check its status | `GET/POST /api/payments/{paymentId}/refund-requests` | Customer |
| Receive a TopUpNet result | `POST /api/callbacks/topupnet` | Biller (public) |
| Find a payment, block or unblock an account | `GET /api/support/payments/{referenceCode}`, `POST /api/support/accounts/{accountId}/block` or `/unblock` | Support |
| Review refund requests | `GET /api/support/refund-requests`, `POST /api/support/refund-requests/{requestId}/approve` or `/reject` | Support |
| Change fees and limits live | `GET /api/admin/config`, `PUT /api/admin/config/{key}` | Admin |
| Upload a settlement file | `POST /api/admin/reconciliation`, `GET /api/admin/reconciliation/{id}` | Admin, support |
| Read daily totals per biller | `GET /api/admin/reports/daily` | Admin |

Biller, service and user management sit under `/api/admin/billers`, `/api/admin/services` and `/api/admin/users`. The OpenAPI spec is the full list.

<br>

## 🏗️ How it works

PayLink is a **modular monolith**: one application, one database, and clear internal modules for accounts, wallets, catalog, payments, billers, fees, fraud, notifications, reconciliation, support, audit and configuration. You deploy one thing, but the code stays split by responsibility.

| 🧱 Piece | 🛠️ Its job |
|---|---|
| **Controllers** | Receive your request, check your role, return a clean response |
| **Services** | Hold the business rules and the transaction boundary |
| **Repositories** | Read and write PostgreSQL |
| **`BillerAdapter`** | One common port; each biller (ElectroCo, AquaCo, TopUpNet) plugs in behind it |
| **Ledger** | Append-only entries that produce your balance; `AVAILABLE` and `HELD` buckets |
| **Holds** | Reserve money before calling a biller, so you can never spend it twice |
| **Outbox + event bus** | Save the state change and the event together, then publish safely in the background |

**Why you can trust the balance:**

- 🔒 **No double spending** — a hold plus row locks stop two payments from using the same money.
- 🔁 **No double charging** — an `Idempotency-Key` and a request fingerprint return the first result again.
- ⏳ **No lost money on silence** — a timeout becomes `UNKNOWN`, the hold stays, and the app re-checks later instead of guessing.
- 📝 **No invisible changes** — payment events and staff actions are written to an audit trail.

Deeper reading: `docs/architecture-overview.md` and the three decision records — `docs/adr/0001-architecture-style.md`, `docs/adr/0002-data-ownership.md`, `docs/adr/ADR-002-module-communication.md`.

<br>

## 🖼️ Design

**Payment lifecycle** — every payment follows this path (`docs/design/stateDiagram-Payment.mmd`):

```mermaid
stateDiagram-v2
    direction TB

    [*] --> Initiated: Customer submits bill payment

    Initiated --> FundsHeld: Fraud checks pass and funds are sufficient
    Initiated --> Rejected: Fraud check fails or funds are insufficient

    FundsHeld --> SentToBiller: Payment request sent to biller

    SentToBiller --> Completed: Biller confirms payment
    SentToBiller --> Failed: Biller refuses payment
    SentToBiller --> Unknown: No biller answer within time limit

    Unknown --> Completed: Biller later confirms via callback, retry or settlement file
    Unknown --> Failed: Biller later refuses or reconciliation finds no payment

    Failed --> Refunded: Hold released back to wallet

    Completed --> Refunded: Support approves customer refund request (FR-27)
    Rejected --> [*]
    Refunded --> [*]

    classDef normal fill:#f8fafc,stroke:#94a3b8,stroke-width:1.5px,color:#334155
    classDef uncertain fill:#fffbeb,stroke:#d97706,stroke-width:2px,color:#78350f
    classDef success fill:#f0fdf4,stroke:#16a34a,stroke-width:3px,color:#14532d
    classDef failure fill:#fef2f2,stroke:#dc2626,stroke-width:1.5px,color:#7f1d1d
    classDef finalbad fill:#fef2f2,stroke:#dc2626,stroke-width:3px,color:#7f1d1d
    classDef finalneutral fill:#f8fafc,stroke:#64748b,stroke-width:3px,color:#334155

    class Initiated,FundsHeld,SentToBiller normal
    class Unknown uncertain
    class Completed success
    class Failed failure
    class Rejected finalbad
    class Refunded finalneutral
```

**A successful payment, step by step** (`docs/design/Pay_Bill_Confirmed-SequenceDiagram.mmd`). This is a simplified view of the real flow:

```mermaid
sequenceDiagram
    autonumber
    actor Customer
    participant PaymentOrchestrator
    participant FeeService
    participant FraudRuleChain
    participant Wallet
    participant BillerAdapter
    participant Biller as Biller (external)
    participant AgentCommissionPolicy

    Customer->>PaymentOrchestrator: POST /api/payments (Idempotency-Key)
    PaymentOrchestrator->>PaymentOrchestrator: look up the idempotency key

    alt Key already used with the same request
        PaymentOrchestrator-->>Customer: original result (no new payment, no new charge)
    else Key used with a different request
        PaymentOrchestrator-->>Customer: 409 Conflict
    else New key
        Note over PaymentOrchestrator: Payment created. State: Initiated

        PaymentOrchestrator->>BillerAdapter: inquire(request)
        Note right of PaymentOrchestrator: Adapter chosen by BillerAdapterFactory
        BillerAdapter->>Biller: bill inquiry
        Biller-->>BillerAdapter: amount due
        BillerAdapter-->>PaymentOrchestrator: BillerResponse

        PaymentOrchestrator->>FeeService: calculateFee(service, amount)
        FeeService-->>PaymentOrchestrator: fee (Money)

        PaymentOrchestrator->>FraudRuleChain: check(payment)
        FraudRuleChain-->>PaymentOrchestrator: PASS

        PaymentOrchestrator->>Wallet: holdFunds(total, reference)
        Note right of Wallet: Wallet row locked, funds checked inside the lock
        Wallet-->>PaymentOrchestrator: Hold (HOLD_PLACED)
        Note over PaymentOrchestrator,Wallet: State: Initiated to FundsHeld

        PaymentOrchestrator->>BillerAdapter: pay(request)
        Note over PaymentOrchestrator,BillerAdapter: State: FundsHeld to SentToBiller
        BillerAdapter->>Biller: payment request
        Biller-->>BillerAdapter: confirmation
        BillerAdapter-->>PaymentOrchestrator: BillerResponse (confirmed)
        Note over PaymentOrchestrator: State: SentToBiller to Completed

        PaymentOrchestrator->>Wallet: convert hold (HOLD_CONVERTED)
        PaymentOrchestrator->>Wallet: record FEE_INCOME

        opt Agent involved
            PaymentOrchestrator->>AgentCommissionPolicy: commission for the fee
            AgentCommissionPolicy-->>PaymentOrchestrator: 40 percent of the fee
            PaymentOrchestrator->>Wallet: credit COMMISSION to the agent wallet
        end

        Note over PaymentOrchestrator: Status change and event are saved together (outbox)
        PaymentOrchestrator-->>Customer: receipt (Completed)
        Note right of Customer: Notifications are sent after commit by the event consumer
    end
```

**More diagrams** (editable sources):

| Diagram | File | Format |
|---|---|---|
| Refused and unknown payments | `docs/design/Pay_Bill_Refused_And_Unknown-SequenceDiagram.mmd` | Mermaid |
| Refunding a failed payment | `docs/design/Refund_Failed_Payment-SequenceDiagram.mmd` | Mermaid |
| Use cases | `docs/design/UseCaseDiagram.puml` | PlantUML |
| Class model | `docs/design/class_diagram.puml` | PlantUML |
| Database ER model | `docs/design/Erdiagram.puml` | PlantUML |

<br>

## 📁 Project structure

```text
src/main/java/com/paylink/       the application, split by module
src/main/resources/
  application.properties         runtime settings and local defaults
  db/migration/V1..V15           database schema and seed data
  static/                        customer, admin and support pages
src/test/java/com/paylink/       unit, controller, adapter and integration tests
mock-billers/                    the fake biller application
docs/requriments.md              requirements (spelled as in the repo)
docs/architecture-overview.md    module map and payment flow
docs/adr/                        the three architecture decision records
docs/design/                     Mermaid and PlantUML diagram sources
docs/electroco-v2-report.md      what changed in ElectroCo v2
docs/mock-billers-contract.md    biller contract and fault behaviour
docs/quality-analysis.md         QA and performance evidence
docs/deployment.md               deploy, health check, rollback
docs/api/openapi.yaml            checked-in API specification
docker-compose.yml  Dockerfile  .env.example  pom.xml  requests.http
.github/workflows/ci.yml
```

<br>

## ⚙️ What the system guarantees

| Topic | What happens | Why it matters to you |
|---|---|---|
| 💰 **Exact money** | `Money` over `BigDecimal`, EGP, 2 decimals, `HALF_UP`; `NUMERIC` columns | Your balance never drifts by a fraction |
| ⏱️ **Biller timeout** | 10 seconds by default; a timeout becomes `UNKNOWN` and the hold stays | Money is reserved, not lost |
| 🔁 **Retries** | Re-check at 1, 5 and 15 minutes, 3 attempts, `queryStatus` only | We never pay a bill twice to "fix" a timeout |
| 🧾 **Idempotency** | Same key + same body returns the first result; different body returns HTTP 409 | Double taps cost nothing |
| 🏷️ **Fees** | Electricity/water 2.50 EGP; mobile 1.5% (min 1.00 EGP); internet 2.00 EGP up to 200 EGP, 4.00 EGP above | The price is predictable |
| 🤝 **Agent commission** | 40% of the fee on completed payments | Agents see their earnings in the ledger |
| 🛡️ **Fraud checks** | Blocked account → single-payment limit (5–10,000 EGP) → daily limit (5,000 basic / 30,000 verified) → velocity (5 per 60 s, 10-minute block) | One bad actor cannot drain the system |
| ↩️ **Refunds** | Customer requests on a completed payment; support approves or rejects | There is a real path to get money back |
| 📩 **Notifications** | SMS and push queued on completed/failed payments, retried 3 times, then `UNDELIVERED` | A failed SMS never changes your payment |
| 📊 **Reconciliation** | Upload a settlement CSV; PayLink compares it with its own records | Differences are found and stored |

<br>

## 🧪 Mock billers and faults

`mock-billers/` is a separate application with its own memory — it shares no database with PayLink. Inside Compose the app reaches it at `http://mock-billers:8081`; from your machine use `http://localhost:8082`.

| Biller | How it speaks | Good test data |
|---|---|---|
| ⚡ **ElectroCo** | REST JSON v1: `GET /api/electroco/bills/{meter}`, `GET /api/electroco/payments/{ref}`, `POST /api/electroco/payments` | Meters `EL-1001` … `EL-1007`; payment must equal the amount due |
| 💧 **AquaCo** | XML over HTTP: `POST /aquaco/inquiry`, `POST /aquaco/pay` | Accounts `200001` (180.00), `200002` (325.50), `200003` (95.75); partial payment allowed, overpayment refused; replies take 2–4 s |
| 📱 **TopUpNet** | REST JSON: `POST /api/topupnet/inquiry`, `POST /api/topupnet/topup`; result arrives later by callback | Any number matching `^01[0125][0-9]{8}$` |

**Make a biller misbehave on purpose** — `GET` or `PUT http://localhost:8082/admin/faults/{biller}`, where the biller is `electroco`, `aquaco` or `topupnet`:

| Mode | What the mock does | What you should see in PayLink |
|---|---|---|
| 🟢 `HEALTHY` | Answers normally (also resets the ElectroCo bill store) | Payment completes |
| 🟡 `SLOW` | Adds a 3-second delay | Payment still completes, just slower |
| 🔴 `TIMEOUT` | Waits 12 seconds, past the app limit | Payment becomes `UNKNOWN`, hold stays |
| 🚫 `REFUSE` | Returns HTTP 422 | Payment fails and the hold is released |

Body: `{"mode":"REFUSE"}`. Default mode is `HEALTHY`.

**TopUpNet special numbers** — the last four digits trigger a scenario:

| Ending | Scenario |
|---|---|
| `9999` | Delays past the app timeout |
| `8888` | Delays, then sends a late `SUCCESS` |
| `6666` | Sends a duplicate `SUCCESS` |
| `0000` | Sends `FAILED` |
| `01099999999` | Inquiry returns 404 |

<br>

## 🔄 ElectroCo v2

Switch versions with one line in `.env`: `ELECTROCO_API_VERSION=v2`. Both adapters register under the same bean name, `ELECTROCO`, so the factory and the payment core do not change.

| Aspect | v1 (default) | v2 |
|---|---|---|
| **Base paths** | `/api/electroco/bills/{meterNumber}`, `/api/electroco/payments` | `/api/electroco/v2/bills/{meterId}`, `/api/electroco/v2/payments/{paymentReference}` |
| **Amounts on the wire** | EGP decimals | Integer **piasters** |
| **Field names** | meter number, reference | `meterId`, `paymentReference`, `amountPiasters`, `billerTransactionId` |
| **Request security** | None | HMAC-SHA256 over method, path, timestamp and raw body |
| **Signature headers** | — | `X-ElectroCo-Timestamp`, `X-ElectroCo-Signature` |
| **Shared secret** | — | `ELECTROCO_HMAC_SECRET` |

EGP ↔ piaster conversion happens only inside `ElectroCoV2Adapter`. The mock rejects stale timestamps and bad signatures. No migration and no core payment, wallet or fee code changed — the full file list is in `docs/electroco-v2-report.md`.

<br>

## 🔧 Configuration

| Variable | What it controls | Notes |
|---|---|---|
| `POSTGRES_DB` | Database name | From `.env.example` |
| `POSTGRES_USER` | Database user | From `.env.example` |
| `POSTGRES_PASSWORD` | Database password | From `.env.example` |
| `JWT_SECRET` | Signs your login tokens | **Required**; generate with `openssl rand -base64 32` |
| `ELECTROCO_API_VERSION` | `v1` or `v2` | Defaults to `v1` |
| `ELECTROCO_HMAC_SECRET` | Shared secret for v2 signatures | Needed only for v2 |

Business values — fees, limits, promotion window, commission, velocity, timeout, retry delays — live in the `configuration_settings` table, seeded by `V2__configuration_settings.sql`. They are read on every call, so an admin change applies to the **next** payment without a redeploy. Every change is audited.

> ℹ️ Two wiring notes: Compose passes `JWT_SECRET` only to the database service, so the app signs tokens with its `application.properties` fallback; and `STAFF_*` overrides are not forwarded to the app, so the seeded demo accounts are the ones you get.

<br>

## ✅ Tests and coverage

| Command | What it checks | Needs Docker? |
|---|---|---|
| `mvn -B verify` | Full suite: unit, controller, adapter and integration tests | ✅ Yes (Testcontainers + PostgreSQL) |
| `mvn -B -f mock-billers/pom.xml test` | Mock biller behaviour | ❌ No |
| `mvn -B verify -Dtest=PaymentPerformanceIT -Dpaylink.perf=true` | Gated performance test | ✅ Yes |

The final report records **488 tests passed**, 0 failed, 0 skipped, with **90.9%** overall line coverage and **92.6%** in the domain packages. `pom.xml` enforces a **70%** line gate and CI uploads the JaCoCo report.

Current checkout, for transparency: 78 application test files and 395 test methods (385 `@Test`, 10 `@ParameterizedTest`), and the last Surefire snapshot holds 460 tests with 0 failures, errors or skips. `[TO FILL: re-run mvn -B verify on the final commit and record one authoritative test and coverage result]`

**Hard cases that are explicitly covered:** `IdempotencyHardCaseIT`, `UnknownPaymentRetryHardCaseIT`, `AquaCoRefusalHardCaseIT`, `WalletConcurrencyIT`, `NotificationHardCaseIT`, `TopUpNetCallbackHardCaseIT`, `ReconciliationHardCase7IT`, `NewBillerIntegrationHardCaseIT`.

**Performance:** `docs/quality-analysis.md` records **6,000 of 6,000** payments completed, 0 failed, in **42.2 seconds** — **142 payments/s** against a target of 100. The p95 target of 500 ms is not measured yet, the report's k6 table is still empty and `load-tests/results/` is empty. `[TO FILL: k6 results and measured p95 latency]`

<br>

## 🔁 CI/CD and rollback

Every push and pull request runs the same pipeline in `.github/workflows/ci.yml`:

| Stage | What it does |
|---|---|
| ☕ **Setup** | Checkout, Java 21 (Temurin) with Maven cache, PostgreSQL 16 service |
| 📦 **Build** | `mvn -B -DskipTests package` |
| 🧹 **Style** | `mvn -B checkstyle:check` |
| 📘 **API lint** | Redocly lint on the OpenAPI spec |
| ✅ **Test** | `mvn -B verify` with JaCoCo upload |
| 🐳 **Images** | Docker builds for the app and the mock billers |
| 🚀 **Deploy** | On `main`: self-hosted runner labelled `paylink`, `docker compose up -d --build`, poll `http://localhost:8081/actuator/health` for `"UP"` |

If the health check fails, the job stops the stack, checks out the previous commit and redeploys. Manual rollback, from `docs/deployment.md`:

```bash
docker compose down
git checkout <previous-commit-sha>
docker compose up -d --build
curl -fsS http://localhost:8081/actuator/health | grep -q '"UP"'
```

<br>
