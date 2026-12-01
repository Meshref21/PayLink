-- Baseline schema generated from the entity model (users, wallets, holds, ledger_entries).
CREATE TABLE users (
    id                 UUID PRIMARY KEY,
    full_name          VARCHAR(255) NOT NULL,
    phone_number       VARCHAR(255) NOT NULL UNIQUE,
    email              VARCHAR(255) UNIQUE,
    password_hash      VARCHAR(255) NOT NULL,
    role               VARCHAR(16)  NOT NULL,
    verification_level VARCHAR(16)  NOT NULL,
    status             VARCHAR(16)  NOT NULL,
    national_id        VARCHAR(255) UNIQUE,
    created_at         TIMESTAMP WITH TIME ZONE    NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE    NOT NULL
);

CREATE TABLE wallets (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL UNIQUE REFERENCES users (id),
    currency   VARCHAR(3)  NOT NULL,
    status     VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE   NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE   NOT NULL
);

CREATE TABLE holds (
    id          UUID PRIMARY KEY,
    wallet_id   UUID         NOT NULL REFERENCES wallets (id),
    payment_id  UUID         NOT NULL UNIQUE,
    amount      NUMERIC(12,2) NOT NULL,
    currency    VARCHAR(3)   NOT NULL,
    status      VARCHAR(16)  NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE    NOT NULL,
    expires_at  TIMESTAMP WITH TIME ZONE    NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE ledger_entries (
    id             UUID PRIMARY KEY,
    wallet_id      UUID          NOT NULL REFERENCES wallets (id),
    hold_id        UUID          REFERENCES holds (id),
    payment_id     UUID,
    commission_id  UUID,
    entry_type     VARCHAR(32)   NOT NULL,
    balance_bucket VARCHAR(16)   NOT NULL,
    direction      VARCHAR(16)   NOT NULL,
    amount         NUMERIC(12,2) NOT NULL,
    currency       VARCHAR(3)    NOT NULL,
    reference_code VARCHAR(64)   NOT NULL UNIQUE,
    description    TEXT,
    created_at     TIMESTAMP WITH TIME ZONE     NOT NULL
);
