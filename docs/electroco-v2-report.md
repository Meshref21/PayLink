# ElectroCo v2 Change Report

- **Project:** PayLink bill-payment and wallet backend
- **Change:** ElectroCo API v2 integration (brief section 2.4 / Phase 2 change request)
- **Branch:** `Feature/electroCoV2`
- **Implementation commit:** `7df916b` — `Added: ElectroCO v2 model[deepseek v4.1]`
- **Merge commit:** `da9e396` — PR #35 into `main`
- **Report date:** 2026-12-18
- **Scope:** protocol integration, configuration and the ElectroCo mock server. No change to the PayLink payment, wallet, ledger, fee, notification, catalog, audit or reconciliation modules.

## 1. Executive summary

ElectroCo v2 changes the wire contract in three ways:

1. **Field names change** — for example `meterNumber` becomes `meterId`, `referenceId` becomes `paymentReference`, and `transactionId` becomes `billerTransactionId`.
2. **Amounts move from EGP to piasters** — v1 sends/receives decimal EGP (`250.50`), v2 uses integer minor units (`25050`).
3. **Every request must be signed** — HMAC-SHA256 over method, path, timestamp and raw body, sent in `X-ElectroCo-Timestamp` and `X-ElectroCo-Signature` headers.

PayLink absorbed this without changing the payment workflow or the money model. The core still sees normalized `BillerRequest` / `BillerResponse` objects in EGP through `Money`. The v2 adapter translates the protocol at the edge, converts EGP↔piasters in one place, and signs requests using a secret supplied by configuration. Both v1 and v2 register as the same `ELECTROCO` bean, selected at startup by `paylink.billers.electroco.api-version`, so `BillerAdapterFactory`, `PaymentOrchestrator`, `WalletServiceImpl`, `FeeService` and all ledger/payment entities remain unchanged.

The change set is 22 files and 934 inserted lines. Every application production change is under `src/main/java/com/paylink/biller/electroco/`; the remaining changes are configuration, the separate `mock-billers` simulator, and tests. No Flyway migration or database schema change was needed.

## 2. Why this change is architecturally important

The brief requires:

- adding a biller or changing a biller API to affect **only Biller Integration and configuration**;
- the ElectroCo v2 change to be absorbed by changing **only the ElectroCo integration**;
- existing modules to remain unchanged.

This report therefore answers three questions:

1. What exactly differs between v1 and v2?
2. Which files did we intend to change, and which files actually changed?
3. How did the architecture prevent the protocol change from leaking into the core?

## 3. v1 vs v2 comparison

### 3.1 Endpoints

| Operation | v1 | v2 |
|---|---|---|
| Bill inquiry | `GET /api/electroco/bills/{meterNumber}` | `GET /api/electroco/v2/bills/{meterId}` |
| Payment | `POST /api/electroco/payments` | `POST /api/electroco/v2/payments` |
| Payment status query | `GET /api/electroco/payments/{referenceId}` | `GET /api/electroco/v2/payments/{paymentReference}` |

The `v2` prefix keeps the two contracts independently routable in the mock server and makes the version switch explicit.

### 3.2 Field mapping

#### Bill inquiry response

| Meaning | v1 field | v2 field | Type change |
|---|---|---|---|
| Meter identifier | `meterNumber` | `meterId` | String → String |
| Customer/account holder | `customerName` | `accountName` | String → String |
| Amount due | `amountDue` | `amountPiasters` | `BigDecimal` EGP → `long` piasters |
| Currency | `currency` | `currencyCode` | String → String |
| Bill status | `status` | `billStatus` | String → String |

#### Payment request

| Meaning | v1 field | v2 field | Type change |
|---|---|---|---|
| Meter identifier | `meterNumber` | `meterId` | String → String |
| Payment reference | `referenceId` | `paymentReference` | String → String |
| Amount | `amount` | `amountPiasters` | `BigDecimal` EGP → `long` piasters |

#### Payment response

| Meaning | v1 field | v2 field | Type change |
|---|---|---|---|
| Biller transaction id | `transactionId` | `billerTransactionId` | String → String |
| Payment reference | `referenceId` | `paymentReference` | String → String |
| Payment status | `status` | `paymentStatus` | String → String |

### 3.3 Amount conversion

| Concern | v1 | v2 |
|---|---|---|
| Wire unit | EGP decimal (`250.50`) | Piasters integer (`25050`) |
| Adapter conversion | `Money.of(bill.amountDue(), bill.currency())` | `Money.ofMinor(bill.amountPiasters(), bill.currencyCode())` for inquiry; `request.amount().toMinorUnits()` for payment |
| Core money type | `Money` / `BigDecimal` in EGP | Same `Money` / `BigDecimal` in EGP |
| Where conversion lives | ElectroCo v1 adapter | **Only** `ElectroCoV2Adapter`; no wallet/ledger change |

This is the key money-boundary rule: piasters never enter the payment, wallet or ledger domain. The v2 adapter converts at the HTTP edge, so the rest of PayLink continues to calculate fees, holds, totals, refunds and audit amounts in exact EGP decimals.

### 3.4 Request signing and security

| Concern | v1 | v2 |
|---|---|---|
| Authentication | None | HMAC-SHA256 signature on every request |
| Signed payload | — | `METHOD + "\n" + PATH + "\n" + TIMESTAMP + "\n" + RAW_BODY` |
| Headers | — | `X-ElectroCo-Timestamp`, `X-ElectroCo-Signature` |
| Secret | — | `ELECTROCO_HMAC_SECRET` from environment/config; never sent on the wire |
| Replay protection | — | 300-second timestamp tolerance |
| Comparison | — | Constant-time comparison in the mock verifier |
| Mock failure response | — | Missing/wrong/stale signature → HTTP 401 `INVALID_SIGNATURE` |

The mock server verifies the signature before processing the request. The app-side signer and mock-side signer/verifier are deliberately kept byte-for-byte compatible, because the mock represents an external company and cannot share PayLink's production code.

### 3.5 Behaviour that intentionally did not change

The adapter still returns the same normalized outcomes that the payment core already understands:

| Situation | Normalized status | Payment-core effect |
|---|---|---|
| Meter not found | `METER_NOT_FOUND` | Inquiry rejected / clear customer error |
| Biller refuses payment | `REFUSED` | Payment failure path, hold release/refund flow |
| Biller unavailable (5xx/empty response) | `UNAVAILABLE` | Retry/Unknown policy as configured |
| HTTP/read timeout | `TIMED_OUT` with `timedOut=true` | Payment becomes `Unknown`, funds stay held |
| Status query has no record yet | `NOT_FOUND` | Not treated as a refusal; payment may still be in flight |

This is why v2 does not require changes in `PaymentOrchestrator`, the payment state classes, the wallet hold/convert/release logic, or the retry/reconciliation code.

## 4. What files we intended to change

Based on the architecture in [ADR-0001](adr/0001-architecture-style.md) and the data ownership rules in [ADR-0002](adr/0002-data-ownership.md), the expected change surface was:

| Area | Expected files | Reason |
|---|---|---|
| Biller integration | `src/main/java/com/paylink/biller/electroco/**` | New protocol adapter, v2 DTOs and signer; keep `BillerAdapter` contract stable |
| Configuration | `src/main/resources/application.properties`, `.env.example`, `docker-compose.yml` | Select v1/v2 and supply the HMAC secret without code changes |
| Mock biller | `mock-billers/**` ElectroCo v2 controller/DTOs/signature verifier | Simulate the external v2 contract and test signature failures |
| Tests | App and mock ElectroCo tests | Prove field mapping, piaster conversion, signing, selection and error mapping |
| Core modules | **None** | Payment, wallet, ledger, fees, audit, notifications, catalog and reconciliation must stay unchanged |

This matches the brief's modifiability target: the change should be in the Biller Integration module and configuration, not in the wallet/payment/fee core.

## 5. Actual changed files

The v2 commit changed **22 files with 934 insertions and 0 deletions**:

### 5.1 PayLink application — production (6 files)

| File | Status | Purpose |
|---|---|---|
| `src/main/java/com/paylink/biller/electroco/ElectroCoV2Adapter.java` | Added | Implements v2 inquiry/payment/status, field mapping, piaster conversion and signed GET/POST |
| `src/main/java/com/paylink/biller/electroco/ElectroCoRequestSigner.java` | Added | HMAC-SHA256 signer for method/path/timestamp/body and header constants |
| `src/main/java/com/paylink/biller/electroco/dto/ElectroCoV2BillResponse.java` | Added | v2 inquiry response fields (`meterId`, `accountName`, `amountPiasters`, `currencyCode`, `billStatus`) |
| `src/main/java/com/paylink/biller/electroco/dto/ElectroCoV2PaymentRequest.java` | Added | v2 payment request fields (`meterId`, `paymentReference`, `amountPiasters`) |
| `src/main/java/com/paylink/biller/electroco/dto/ElectroCoV2PaymentResponse.java` | Added | v2 payment response fields (`billerTransactionId`, `paymentReference`, `paymentStatus`) |
| `src/main/java/com/paylink/biller/electroco/ElectroCoAdapter.java` | Modified (5 lines) | Adds `@ConditionalOnProperty` so v1 is active when `api-version=v1` or the property is absent |

**No existing core production file was modified.** The only modified existing app production file is the v1 adapter, and the change is only the startup condition.

### 5.2 PayLink application — configuration (1 file)

| File | Status | Purpose |
|---|---|---|
| `src/main/resources/application.properties` | Modified (4 lines) | Adds `paylink.billers.electroco.api-version` (default `v1`) and `paylink.billers.electroco.hmac-secret` from environment |

### 5.3 Mock biller — production (7 files)

| File | Status | Purpose |
|---|---|---|
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/ElectroCoV2Controller.java` | Added | v2 mock endpoints for bills/payments/status, signature verification, fault modes and v2 response mapping |
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/ElectroCoRequestSigner.java` | Added | Mock-side HMAC signer kept compatible with the app signer |
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/ElectroCoSignatureVerifier.java` | Added | Verifies timestamp window, signature headers and HMAC using constant-time comparison |
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/dto/BillInquiryV2Response.java` | Added | Mock v2 inquiry response |
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/dto/PaymentV2Request.java` | Added | Mock v2 payment request |
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/dto/PaymentV2Response.java` | Added | Mock v2 payment response |
| `mock-billers/src/main/java/com/paylink/mockbillers/electroco/ElectroCoExceptionHandler.java` | Modified (14 lines) | Adds `InvalidSignatureException` → HTTP 401 `INVALID_SIGNATURE` response |

The mock server is a separate deployable because it represents an external biller, not part of PayLink's core.

### 5.4 Mock biller — configuration (1 file)

| File | Status | Purpose |
|---|---|---|
| `mock-billers/src/main/resources/application.properties` | Modified (2 lines) | Adds mock HMAC secret and 300-second signature tolerance |

### 5.5 Deployment/configuration files (2 files)

| File | Status | Purpose |
|---|---|---|
| `.env.example` | Modified (4 lines) | Documents `ELECTROCO_API_VERSION` and `ELECTROCO_HMAC_SECRET` |
| `docker-compose.yml` | Modified (3 lines) | Passes the version/secret to `app` and the secret to `mock-billers` |

### 5.6 Application tests (3 files)

| File | Status | Purpose |
|---|---|---|
| `src/test/java/com/paylink/biller/electroco/ElectroCoV2AdapterTest.java` | Added | v2 fields, piaster conversion, request body, signature headers, 404/422/5xx/timeout mapping |
| `src/test/java/com/paylink/biller/electroco/ElectroCoRequestSignerTest.java` | Added | Known HMAC test vectors for signed GET and POST |
| `src/test/java/com/paylink/biller/electroco/ElectroCoAdapterSelectionTest.java` | Added | Default is v1; `api-version=v2` selects v2; exactly one `ELECTROCO` adapter bean |

### 5.7 Mock-biller tests (2 files)

| File | Status | Purpose |
|---|---|---|
| `mock-billers/src/test/java/com/paylink/mockbillers/electroco/ElectroCoV2ControllerTest.java` | Added | Signed inquiry/payment, paid-bill update, missing/wrong/stale signature, refusal fault |
| `mock-billers/src/test/java/com/paylink/mockbillers/electroco/ElectroCoRequestSignerTest.java` | Added | Verifies mock-side signer against the same known vectors |

### 5.8 What was not changed

The following modules have no files in the v2 commit:

- `src/main/java/com/paylink/payment/` — `PaymentOrchestrator`, `Payment`, state classes, `PaymentStatusChangeRecorder`, retry/refund/outbox code
- `src/main/java/com/paylink/wallet/` — wallets, holds, ledger entries, balance logic
- `src/main/java/com/paylink/fees/` — fee strategies, fee rules, promotion
- `src/main/java/com/paylink/audit/` — audit recorder/log
- `src/main/java/com/paylink/notification/` — notification consumer/templates/retry
- `src/main/java/com/paylink/catalog/` — billers/services/input fields
- `src/main/java/com/paylink/reconciliation/` — settlement reports/discrepancies
- `src/main/resources/db/migration/` — no new migration, no table/column change

This was verified from the commit file list: after excluding `biller/electroco`, configuration and mock-biller/test files, no core production file appears.

## 6. How the architecture absorbed the change

### 6.1 Adapter boundary: protocol differences stop at `biller/electroco`

`PaymentOrchestrator` calls the `BillerAdapter` interface:

```java
BillerResponse response = adapter.inquire(request);
BillerResponse response = adapter.pay(request);
BillerResponse response = adapter.queryStatus(reference);
```

It passes a normalized `BillerRequest` containing `Money amount` and `inputFields` (for ElectroCo, `meterNumber`). It receives a normalized `BillerResponse` containing `reference`, `billerTransactionId`, `status`, `message`, `timedOut` and optional `amountDue`. It never sees:

- v1 field names (`meterNumber`, `customerName`, `amountDue`, `currency`, `status`, `referenceId`, `transactionId`);
- v2 field names (`meterId`, `accountName`, `amountPiasters`, `currencyCode`, `billStatus`, `paymentReference`, `billerTransactionId`, `paymentStatus`);
- EGP/piaster conversion;
- HMAC headers or signing logic.

Therefore the payment state machine, hold placement/conversion/release, fee calculation, ledger entries, audit rows, notifications, retries and reconciliation are untouched.

### 6.2 Factory boundary: both versions use the same biller code

Both adapters are declared as:

```java
@Component("ELECTROCO")
```

`BillerAdapterFactory` is unchanged. It resolves adapters by normalized biller code and does not know whether the selected bean is v1 or v2. This is what allows a startup configuration switch without editing the factory or the orchestrator.

### 6.3 Startup selection: one bean, controlled by configuration

`ElectroCoAdapter` (v1):

```java
@ConditionalOnProperty(
    name = "paylink.billers.electroco.api-version",
    havingValue = "v1",
    matchIfMissing = true)
```

`ElectroCoV2Adapter` (v2):

```java
@ConditionalOnProperty(
    name = "paylink.billers.electroco.api-version",
    havingValue = "v2")
```

Consequences:

- v1 remains the default when the property is absent, so existing deployments keep working.
- v2 is enabled by setting `ELECTROCO_API_VERSION=v2`.
- Exactly one `BillerAdapter` named `ELECTROCO` exists in the context.
- Rollback is configuration-only: set `ELECTROCO_API_VERSION=v1` and restart; no database migration rollback is needed.

### 6.4 Configuration boundary: deployment settings, not business data

The version and secret are environment/property values, not rows in `configuration_settings`:

```properties
paylink.billers.electroco.api-version=${ELECTROCO_API_VERSION:v1}
paylink.billers.electroco.hmac-secret=${ELECTROCO_HMAC_SECRET:dev-electroco-hmac-secret}
```

`docker-compose.yml` passes `ELECTROCO_API_VERSION` and `ELECTROCO_HMAC_SECRET` to the app, and the secret to the mock biller. `.env.example` documents both. The secret is never written to the database and never sent in a request; only the timestamp and signature headers are sent.

### 6.5 Money boundary: piasters only inside the adapter

The core uses exact `Money`/`BigDecimal` EGP values. The v2 adapter performs exactly two conversions:

- **Inquiry:** `Money.ofMinor(bill.amountPiasters(), bill.currencyCode())`
- **Payment:** `request.amount().toMinorUnits()`

The v2 DTOs use `long amountPiasters`, while the core `BillerRequest`/`BillerResponse` still use `Money`. This keeps fee calculation, holds, ledger entries and refunds in the same EGP representation as v1 and prevents a unit mismatch from reaching the wallet.

### 6.6 Security boundary: HMAC only in the integration/mock

The app signer builds:

```text
METHOD
PATH
TIMESTAMP
RAW_BODY
```

and signs it with HMAC-SHA256 using `ELECTROCO_HMAC_SECRET`. It sends:

```text
X-ElectroCo-Timestamp: <epoch seconds>
X-ElectroCo-Signature: <hex digest>
```

The mock verifier rejects missing, malformed, wrong or stale signatures with HTTP 401 `INVALID_SIGNATURE`. The 300-second window limits replay. This logic is confined to the ElectroCo integration and the mock biller; no other module or biller adapter is affected.

### 6.7 Mock boundary: external contract simulation

`mock-billers` is a separate Spring Boot application. The v2 mock controller uses its own DTOs and signer/verifier and supports the same fault modes as v1 (for example `REFUSE`, `SLOW`, `TIMEOUT`). This lets tests exercise:

- signed v2 inquiry and payment;
- piaster values and paid-bill state;
- missing/wrong/stale signature rejection;
- refusal and error mapping.

Because the mock is separate from PayLink, its code changes do not count as core module changes.

## 7. Test evidence

Targeted ElectroCo tests were run after the change:

### PayLink app

| Test class | Tests | Result |
|---|---:|---|
| `ElectroCoAdapterTest` (v1 regression) | 6 | Passed |
| `ElectroCoV2AdapterTest` | 7 | Passed |
| `ElectroCoRequestSignerTest` | 2 | Passed |
| `ElectroCoAdapterSelectionTest` | 2 | Passed |
| **Total** | **17** | **0 failures / 0 errors** |

The v2 adapter test verifies:

- inquiry uses v2 fields and converts `25050` piasters → `250.50 EGP`;
- payment sends `meterId`, `paymentReference`, `amountPiasters` and signs the raw body;
- status query uses `/v2/payments/{paymentReference}`;
- meter-not-found → `METER_NOT_FOUND`;
- refusal → `REFUSED`;
- server error → `UNAVAILABLE`;
- timeout → `TIMED_OUT`.

### Mock biller

| Test class | Tests | Result |
|---|---:|---|
| `ElectroCoControllerTest` (v1 regression) | 5 | Passed |
| `ElectroCoV2ControllerTest` | 6 | Passed |
| `ElectroCoRequestSignerTest` | 2 | Passed |
| **Total** | **13** | **0 failures / 0 errors** |

The mock v2 test verifies:

- signed inquiry returns `meterId`, `accountName`, `amountPiasters`, `currencyCode`, `billStatus`;
- missing signature → 401;
- wrong signature → 401;
- stale signature → 401;
- signed payment confirms and marks the bill `PAID`;
- refusal fault → 422 `BILLER_REFUSED`.

Known signing vectors used by both sides:

```text
GET  /api/electroco/v2/bills/EL-1001
timestamp = 1700000000
secret    = test-secret
signature = 04b8d2c131755e4306b7fd161547ae784aa511857e441a3b9a5b37893fcea652

POST /api/electroco/v2/payments
timestamp = 1700000000
secret    = test-secret
body      = {"meterId":"EL-1001","paymentReference":"REF-1","amountPiasters":25050}
signature = 0cbaa167c3594750ea178fdd1b53746ed50840b57b139e67be2af64d027ec75b
```

## 8. Why this satisfies the brief

| Brief requirement | How this change satisfies it |
|---|---|
| ElectroCo v2 changes field names | v2 DTOs and adapter map new names; core still uses normalized objects |
| Amounts move to piasters | Conversion only in `ElectroCoV2Adapter` using `Money.toMinorUnits` / `Money.ofMinor` |
| Every request must be signed | HMAC-SHA256 signer + headers; mock verifier enforces signature and timestamp |
| Only integration/configuration should change | Production changes are limited to `biller/electroco`, config files, mock biller and tests; no core payment/wallet/fee/ledger changes |
| Existing v1 must keep working | v1 remains default; `matchIfMissing=true`; v1 regression tests pass |
| Easy rollback | Set `ELECTROCO_API_VERSION=v1` and restart; no schema change |
| Tests for the change | 17 app ElectroCo tests and 13 mock ElectroCo tests pass, including signature and field mapping |

## 9. Limitations and follow-ups

- The v2 mock server uses an in-memory `ElectroCoBillStore`; it is a simulator, not production persistence.
- The HMAC secret is shared between app and mock through environment variables for local/demo use. Real deployments must use a managed secret and rotate it out of band.
- The v2 adapter signs with the app clock, and the mock verifier accepts a 300-second timestamp window; production clocks must be synchronized (NTP) to avoid false `INVALID_SIGNATURE` failures.
- This report covers the protocol change only. Full end-to-end Docker/Testcontainers integration against a running mock stack is a separate verification step; targeted app/mock tests passed during this report check.
- The existing `docs/mock-billers-contract.md` remains the general mock contract document; this report is the v2-specific change record.

## 10. Change-set verification commands

The report can be reproduced with:

```bash
# List every file in the v2 implementation commit
git show --name-status --format= 7df916b

# Confirm no core production file appears
git show --name-only --format= 7df916b \
  | grep -vE 'electroco|application.properties|docker-compose|\.env' \
  || echo "No core files changed"

# Run the app ElectroCo tests
mvn -o -q \
  -Dtest='ElectroCoAdapterTest,ElectroCoV2AdapterTest,ElectroCoRequestSignerTest,ElectroCoAdapterSelectionTest' \
  test

# Run the mock ElectroCo tests
cd mock-billers
mvn -o -q \
  -Dtest='ElectroCoControllerTest,ElectroCoV2ControllerTest,ElectroCoRequestSignerTest' \
  test
```

**Result:** 22 files changed, 934 insertions, 0 deletions; app ElectroCo tests 17/17 passed; mock ElectroCo tests 13/13 passed.
