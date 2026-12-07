ALTER TABLE users
    ADD COLUMN blocked_until TIMESTAMPTZ;

CREATE INDEX idx_payments_customer_created_at
    ON payments (customer_id, created_at);

INSERT INTO configuration_settings (setting_key, setting_value, description) VALUES
    ('limit.payment.min', '5.00', 'Minimum single payment amount (EGP)'),
    ('limit.payment.max', '10000.00', 'Maximum single payment amount (EGP)'),
    ('limit.daily.basic', '5000.00', 'Daily payment limit for basic accounts (EGP)'),
    ('limit.daily.verified', '30000.00', 'Daily payment limit for verified accounts (EGP)'),
    ('velocity.max_payments', '5', 'Maximum payment count in the velocity window'),
    ('velocity.window_seconds', '60', 'Velocity sliding-window length (seconds)'),
    ('velocity.block_minutes', '10', 'Temporary account block duration (minutes)'),
    ('fraud.time_zone', 'Africa/Cairo', 'Timezone used for daily fraud limits')
ON CONFLICT (setting_key) DO NOTHING;