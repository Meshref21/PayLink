-- =============================================================================
-- V10__seed_topup_net.sql : align TopUpNet catalog seed with TOPUP_NET adapter
-- contract (code = TOPUP_NET, required input field = phone_number with Egyptian
-- mobile carrier prefix validation, MOBILE_TOPUP 5.00..10000.00, PERCENTAGE fee).
-- =============================================================================

INSERT INTO billers (id, name, code, active)
VALUES ('10000000-0000-0000-0000-000000000003', 'TopUpNet', 'TOPUP_NET', TRUE)
ON CONFLICT (id) DO UPDATE
    SET name   = EXCLUDED.name,
        code   = EXCLUDED.code,
        active = EXCLUDED.active;

INSERT INTO biller_services (id, biller_id, type, min_amount, max_amount, active)
VALUES ('20000000-0000-0000-0000-000000000003',
        '10000000-0000-0000-0000-000000000003',
        'MOBILE_TOPUP',
        5.00,
        10000.00,
        TRUE)
ON CONFLICT (id) DO UPDATE
    SET biller_id  = EXCLUDED.biller_id,
        type       = EXCLUDED.type,
        min_amount = EXCLUDED.min_amount,
        max_amount = EXCLUDED.max_amount,
        active     = EXCLUDED.active;

UPDATE input_fields
SET name               = 'phone_number',
    type               = 'PHONE',
    required           = TRUE,
    validation_pattern = '^01[0125][0-9]{8}$'
WHERE service_id = '20000000-0000-0000-0000-000000000003'
  AND name IN ('phoneNumber', 'phone_number');

INSERT INTO input_fields (service_id, name, type, required, validation_pattern)
SELECT '20000000-0000-0000-0000-000000000003',
       'phone_number',
       'PHONE',
       TRUE,
       '^01[0125][0-9]{8}$'
WHERE NOT EXISTS (
    SELECT 1
    FROM input_fields
    WHERE service_id = '20000000-0000-0000-0000-000000000003'
      AND name = 'phone_number'
);

INSERT INTO fee_rules (service_id, rule_type)
VALUES ('20000000-0000-0000-0000-000000000003', 'PERCENTAGE')
ON CONFLICT (service_id) DO UPDATE
    SET rule_type = EXCLUDED.rule_type;

INSERT INTO configuration_settings (setting_key, setting_value, description)
VALUES ('fee.percentage.rate', '0.015', 'Mobile top-up fee rate (1.5 percent)'),
       ('fee.percentage.min', '1.00', 'Mobile top-up minimum fee (EGP)'),
       ('commission.agent.percentage', '0.40', 'Agent commission as a share of the service fee')
ON CONFLICT (setting_key) DO NOTHING;
