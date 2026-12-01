# Paylink

## Try it locally

```bash
docker compose up --build
```

1. Register: `POST /auth/register` with `{"fullName", "phoneNumber", "email", "password"}`
2. Login: `POST /auth/login` with `{"phoneNumber", "password"}` → returns a `token` (JWT, valid 24 h)
3. Use it: send header `Authorization: Bearer <token>` on every other request, e.g.
   `GET /wallet/balance` → `{"available", "held", "currency"}`
4. Top up: `POST /wallet/topup` with `{"amount": 500.00, "source": "simulated card"}`

Health check: `GET /actuator/health` (no token needed).

**Agents** self-register the same way: `POST /auth/register/agent` with
`{"fullName", "phoneNumber", "email", "password", "agentCode"}` — agents own a wallet too
and earn 40% commission on completed payments (FR-17).

**Staff accounts** (no wallet by design — they administer the system) are seeded at first
startup: admin `01000000000` and support `01000000001`, password from `STAFF_ADMIN_PASSWORD` /
`STAFF_SUPPORT_PASSWORD` in `.env` (defaults in `.env.example`). Staff logins get 403 on
wallet endpoints.

