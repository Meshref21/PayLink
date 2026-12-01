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

