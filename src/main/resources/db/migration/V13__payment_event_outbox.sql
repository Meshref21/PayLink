CREATE TABLE payment_event_outbox (
    id            UUID PRIMARY KEY,
    event_type    VARCHAR(64) NOT NULL,
    payload       TEXT NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at  TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error    TEXT
);

CREATE INDEX idx_payment_event_outbox_pending
    ON payment_event_outbox (created_at)
    WHERE published_at IS NULL;

CREATE TABLE payment_event_receipts (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id      UUID NOT NULL REFERENCES payment_event_outbox (id),
    consumer_name VARCHAR(64) NOT NULL,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_payment_event_receipt_consumer UNIQUE (event_id, consumer_name)
);
