-- =============================================================================
-- V11__payment_retry_schedule.sql : persist retry attempt counter and next
-- scheduled retry timestamp on payments so UNKNOWN payment retries survive
-- application restarts (FR-13).
-- =============================================================================

ALTER TABLE payments
    ADD COLUMN retry_attempt INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_retry_at TIMESTAMPTZ;

CREATE INDEX idx_payments_unknown_next_retry
    ON payments (state, next_retry_at);
