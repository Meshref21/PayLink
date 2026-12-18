# PayLink

PayLink bill-payment and wallet backend (EGP).

## Run it

```bash
cp .env.example .env && echo "JWT_SECRET=PIfFqzcvFDqJo1Mb+MnDeXblBwDfh0XYmAjpIhpq4YM=" >> .env
docker compose up --build
```

- **Swagger UI:** http://localhost:8081/swagger-ui.html
- **OpenAPI Spec:** [docs/api/openapi.yaml](docs/api/openapi.yaml)

