-- =============================================================================
-- V7__idempotency_request_hash.sql
-- Stores a SHA-256 fingerprint of request parameters on idempotency_keys so
-- reusing an Idempotency-Key with different parameters can return 409 Conflict.
-- =============================================================================

ALTER TABLE idempotency_keys
    ALTER COLUMN idempotency_key TYPE VARCHAR(128);

ALTER TABLE idempotency_keys
    ADD COLUMN request_hash VARCHAR(64) NOT NULL DEFAULT '';

ALTER TABLE idempotency_keys
    ALTER COLUMN request_hash DROP DEFAULT;
