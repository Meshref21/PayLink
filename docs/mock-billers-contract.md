# Mock Billers Contract — ElectroCo

## Base URLs
- **Inside Docker Compose (PayLink -> mock-billers):** `http://mock-billers:8081`
- **From Host Machine (Local/Manual curl):** `http://localhost:8082`

## Fault Behavior (`biller = "electroco"`)
- `HEALTHY`: Normal responses.
- `SLOW`: Sleeps `3000ms` (configurable), then returns normal response (succeeds under 10s timeout).
- `TIMEOUT`: Sleeps `12000ms` (configurable), causing PayLink's 10s `RestClient` to time out.
- `REFUSE`: Inquiry still succeeds (`200`), Pay returns `422 Unprocessable Entity` with `{"error":"BILLER_REFUSED","message":"Payment refused by ElectroCo"}`.

## 1. Bill Inquiry
- **Request:** `GET /api/electroco/bills/{meterNumber}`
- **200 OK (Found):**
  ```json
  {
    "meterNumber": "EL-1001",
    "customerName": "Ahmed Hassan",
    "amountDue": 250.50,
    "currency": "EGP",
    "status": "UNPAID"
  }