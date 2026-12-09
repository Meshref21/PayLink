-- =============================================================================
-- V11__payment_retry_schedule.sql : re-query plan for Unknown payments (brief 2.6)
--   retry_attempts : status re-queries already made
--   next_retry_at  : when the next one is due (NULL = nothing planned)
-- =============================================================================
ALTER TABLE payments ADD COLUMN retry_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE payments ADD COLUMN next_retry_at  TIMESTAMPTZ;

CREATE INDEX idx_payments_next_retry
    ON payments (next_retry_at)
    WHERE next_retry_at IS NOT NULL;

INSERT INTO configuration_settings (setting_key, setting_value, description)
VALUES
    ('retry.unknown.delays_minutes', '1,5,15',
     'Re-query delays for an Unknown payment (minutes)'),
    ('retry.unknown.max_attempts', '3',
     'Re-query attempts before waiting for reconciliation')
ON CONFLICT (setting_key) DO UPDATE
SET setting_value = EXCLUDED.setting_value,
    description = EXCLUDED.description;