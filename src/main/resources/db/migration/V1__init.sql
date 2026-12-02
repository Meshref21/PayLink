-- =============================================================================
-- V1__init.sql : core schema for PayLink (PostgreSQL)
-- Rule: money columns are NUMERIC(19,2), never float/double (brief section 2.6)
-- Rule: never edit this file after it has been merged; add V3, V4... instead
-- =============================================================================

-- ---------- Accounts and Wallet ----------------------------------------------

CREATE TABLE users (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name          VARCHAR(100) NOT NULL,
    phone              VARCHAR(20)  NOT NULL UNIQUE,
    email              VARCHAR(100),
    password_hash      VARCHAR(100) NOT NULL,
    role               VARCHAR(20)  NOT NULL
                       CHECK (role IN ('CUSTOMER', 'AGENT', 'ADMIN', 'SUPPORT')),
    verification_level VARCHAR(20)  NOT NULL DEFAULT 'BASIC'
                       CHECK (verification_level IN ('BASIC', 'VERIFIED')),
    active             BOOLEAN      NOT NULL DEFAULT TRUE,
    agent_code         VARCHAR(30)  UNIQUE,
    commission_rate    NUMERIC(5,4),
    created_at         TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE wallets (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id    BIGINT      NOT NULL UNIQUE REFERENCES users (id),
    status     VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
               CHECK (status IN ('ACTIVE', 'SUSPENDED', 'CLOSED')),
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- The ledger records every money movement. A balance is the SUM of entries.
CREATE TABLE ledger_entries (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    wallet_id  BIGINT        NOT NULL REFERENCES wallets (id),
    type       VARCHAR(30)   NOT NULL
               CHECK (type IN ('TOP_UP', 'HOLD_PLACED', 'HOLD_RELEASED',
                               'HOLD_CONVERTED', 'PAYMENT_SETTLED', 'REFUND',
                               'COMMISSION', 'FEE_INCOME')),
    direction  VARCHAR(10)   NOT NULL CHECK (direction IN ('CREDIT', 'DEBIT')),
    amount     NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    reference  VARCHAR(100)  NOT NULL,
    created_at TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_ledger_entries_wallet ON ledger_entries (wallet_id);

CREATE TABLE auth_tokens (
    token      VARCHAR(100) PRIMARY KEY,
    user_id    BIGINT    NOT NULL REFERENCES users (id),
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------- Biller Catalog ---------------------------------------------------

CREATE TABLE billers (
    id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name   VARCHAR(100) NOT NULL,
    code   VARCHAR(30)  NOT NULL UNIQUE,
    active BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE biller_services (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    biller_id  BIGINT        NOT NULL REFERENCES billers (id),
    type       VARCHAR(30)   NOT NULL,
    min_amount NUMERIC(19,2) NOT NULL,
    max_amount NUMERIC(19,2) NOT NULL,
    active     BOOLEAN       NOT NULL DEFAULT TRUE,
    CHECK (min_amount <= max_amount)
);

CREATE TABLE input_fields (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    service_id         BIGINT       NOT NULL REFERENCES biller_services (id),
    name               VARCHAR(50)  NOT NULL,
    type               VARCHAR(30)  NOT NULL,
    required           BOOLEAN      NOT NULL DEFAULT TRUE,
    validation_pattern VARCHAR(100)
);

-- ---------- Fees and Commissions ---------------------------------------------
-- Says WHICH fee strategy a service uses. The fee NUMBERS live in
-- configuration_settings (V2), so they are never hard-coded.

CREATE TABLE fee_rules (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    service_id BIGINT      NOT NULL UNIQUE REFERENCES biller_services (id),
    rule_type  VARCHAR(20) NOT NULL
               CHECK (rule_type IN ('FIXED', 'PERCENTAGE', 'TIERED')),
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------- Payment Processing -----------------------------------------------

CREATE TABLE payments (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reference    VARCHAR(100)  NOT NULL UNIQUE,
    user_id      BIGINT        NOT NULL REFERENCES users (id),
    agent_id     BIGINT        REFERENCES users (id),
    wallet_id    BIGINT        NOT NULL REFERENCES wallets (id),
    service_id   BIGINT        NOT NULL REFERENCES biller_services (id),
    amount       NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    fee          NUMERIC(19,2) NOT NULL CHECK (fee >= 0),
    total        NUMERIC(19,2) NOT NULL CHECK (total > 0),
    state        VARCHAR(20)   NOT NULL
                 CHECK (state IN ('INITIATED', 'FUNDS_HELD', 'SENT_TO_BILLER',
                                  'COMPLETED', 'FAILED', 'UNKNOWN',
                                  'REJECTED', 'REFUNDED')),
    input_values TEXT,
    created_at   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_payments_user ON payments (user_id);

-- Full life-cycle history of every payment (support searches it, FR-20)
CREATE TABLE payment_status_history (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_id BIGINT      NOT NULL REFERENCES payments (id),
    from_state VARCHAR(20),
    to_state   VARCHAR(20) NOT NULL,
    reason     VARCHAR(255),
    changed_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_payment_history_payment ON payment_status_history (payment_id);

-- Money reserved for a payment that is not yet confirmed
CREATE TABLE holds (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    wallet_id   BIGINT        NOT NULL REFERENCES wallets (id),
    payment_id  BIGINT        NOT NULL UNIQUE REFERENCES payments (id),
    amount      NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    status      VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE'
                CHECK (status IN ('ACTIVE', 'RELEASED', 'CONVERTED')),
    created_at  TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at TIMESTAMP
);

-- Same key sent twice = one payment (FR-10)
CREATE TABLE idempotency_keys (
    idempotency_key VARCHAR(100) PRIMARY KEY,
    user_id         BIGINT    REFERENCES users (id),
    original_result TEXT,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ---------- Notifications ----------------------------------------------------

CREATE TABLE notifications (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     BIGINT      NOT NULL REFERENCES users (id),
    payment_id  BIGINT      REFERENCES payments (id),
    channel     VARCHAR(10) NOT NULL CHECK (channel IN ('SMS', 'EMAIL', 'PUSH')),
    content     TEXT        NOT NULL,
    status      VARCHAR(10) NOT NULL DEFAULT 'PENDING'
                CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    retry_count INTEGER     NOT NULL DEFAULT 0,
    created_at  TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    sent_at     TIMESTAMP
);
CREATE INDEX idx_notifications_user ON notifications (user_id);

-- ---------- Cross-cutting ----------------------------------------------------
-- Append-only: the code only INSERTs here. "when" is a reserved SQL word,
-- so the column is called occurred_at.

CREATE TABLE audit_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    who         VARCHAR(100) NOT NULL,
    why         VARCHAR(255),
    action      VARCHAR(50)  NOT NULL,
    entity_type VARCHAR(50),
    entity_id   VARCHAR(50),
    occurred_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);