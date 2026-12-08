-- =============================================================================
-- V8__fraud_rules.sql : support for the fraud-check chain (brief section 2.6)
--   * customers.blocked_until : temporary block set by the Velocity rule
--   * limit.daily.zone        : time zone used for the daily-limit midnight reset
--   * index for the velocity / daily-limit queries on payments
-- Other fraud keys (limit.*, velocity.*) were seeded in V2.
-- =============================================================================

ALTER TABLE customers ADD COLUMN blocked_until TIMESTAMPTZ;

INSERT INTO configuration_settings (setting_key, setting_value, description) VALUES
('limit.daily.zone', 'Africa/Cairo', 'Time zone where the daily limit resets at midnight')
ON CONFLICT (setting_key) DO NOTHING;

CREATE INDEX IF NOT EXISTS idx_payments_customer_created
    ON payments (customer_id, created_at);