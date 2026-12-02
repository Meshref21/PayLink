-- =============================================================================
-- V2__configuration_settings.sql : business rules as data, not code
-- Source: brief section 2.6 (business rules) and FR-24 (edit without redeploy)
-- Values are stored as text; ConfigService converts them to the right type.
-- =============================================================================

CREATE TABLE configuration_settings (
    setting_key   VARCHAR(100) PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL,
    description   VARCHAR(255),
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO configuration_settings (setting_key, setting_value, description) VALUES
-- Limits
('limit.daily.basic',          '5000.00',  'Daily payment limit, basic account (EGP)'),
('limit.daily.verified',       '30000.00', 'Daily payment limit, verified account (EGP)'),
('limit.payment.min',          '5.00',     'Minimum single payment (EGP)'),
('limit.payment.max',          '10000.00', 'Maximum single payment (EGP)'),

-- Fees
('fee.fixed.amount',           '2.50',     'Fixed fee for electricity and water (EGP)'),
('fee.percentage.rate',        '0.015',    'Mobile top-up fee rate (1.5 percent)'),
('fee.percentage.min',         '1.00',     'Mobile top-up minimum fee (EGP)'),
('fee.tiered.threshold',       '200.00',   'Internet fee tier boundary (EGP)'),
('fee.tiered.low',             '2.00',     'Internet fee up to the threshold (EGP)'),
('fee.tiered.high',            '4.00',     'Internet fee above the threshold (EGP)'),

-- Promotion (disabled by default; admin sets biller code and dates)
('promotion.enabled',          'false',    'Is a zero-fee promotion running'),
('promotion.biller_code',      'NONE',     'Biller code that gets a zero fee'),
('promotion.start',            '2026-01-01T00:00:00', 'Promotion start'),
('promotion.end',              '2026-01-01T00:00:00', 'Promotion end'),

-- Commission
('commission.agent.percentage','0.40',     'Agent commission as a share of the service fee'),

-- Fraud: velocity rule
('velocity.max_payments',      '5',        'Max payments inside the window'),
('velocity.window_seconds',    '60',       'Velocity window length (seconds)'),
('velocity.block_minutes',     '10',       'Block duration after breaking the rule (minutes)'),

-- Billers and retries
('biller.timeout_seconds',     '10',       'Live biller timeout before payment becomes Unknown'),
('retry.unknown.delays_minutes','1,5,15',  'Re-query delays for an Unknown payment (minutes)'),
('retry.unknown.max_attempts', '3',        'Re-query attempts before waiting for reconciliation'),

-- Notifications
('notification.max_retries',   '3',        'Retries for a failed SMS or email before undelivered');