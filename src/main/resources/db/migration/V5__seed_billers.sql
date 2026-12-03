-- V5__seed_billers.sql : seed 4 billers + services + input fields + fee rules (FR-6/7/16)
-- Fixed UUIDs on purpose: Pair 2's mock billers, adapters and tests can reference them.
-- Fee NUMBERS stay in configuration_settings (V2); fee_rules only picks the strategy.

INSERT INTO billers (id, name, code, active) VALUES
 ('10000000-0000-0000-0000-000000000001', 'ElectroCo', 'ELECTROCO', TRUE),
 ('10000000-0000-0000-0000-000000000002', 'AquaCo',    'AQUACO',    TRUE),
 ('10000000-0000-0000-0000-000000000003', 'TopUpNet',  'TOPUPNET',  TRUE),
 ('10000000-0000-0000-0000-000000000004', 'NetCo',     'NETCO',     TRUE);

INSERT INTO biller_services (id, biller_id, type, min_amount, max_amount, active) VALUES
 ('20000000-0000-0000-0000-000000000001', '10000000-0000-0000-0000-000000000001', 'ELECTRICITY',  5.00, 10000.00, TRUE),
 ('20000000-0000-0000-0000-000000000002', '10000000-0000-0000-0000-000000000002', 'WATER',        5.00, 10000.00, TRUE),
 ('20000000-0000-0000-0000-000000000003', '10000000-0000-0000-0000-000000000003', 'MOBILE_TOPUP', 5.00, 10000.00, TRUE),
 ('20000000-0000-0000-0000-000000000004', '10000000-0000-0000-0000-000000000004', 'INTERNET',     5.00, 10000.00, TRUE);

INSERT INTO input_fields (service_id, name, type, required, validation_pattern) VALUES
 ('20000000-0000-0000-0000-000000000001', 'meterNumber',   'TEXT',  TRUE, '^[0-9]{8,12}$'),
 ('20000000-0000-0000-0000-000000000002', 'accountNumber', 'TEXT',  TRUE, '^[0-9]{6,12}$'),
 ('20000000-0000-0000-0000-000000000003', 'phoneNumber',   'PHONE', TRUE, '^01[0-9]{9}$'),
 ('20000000-0000-0000-0000-000000000004', 'subscriberId',  'TEXT',  TRUE, '^[0-9]{6,12}$');

INSERT INTO fee_rules (service_id, rule_type) VALUES
 ('20000000-0000-0000-0000-000000000001', 'FIXED'),
 ('20000000-0000-0000-0000-000000000002', 'FIXED'),
 ('20000000-0000-0000-0000-000000000003', 'PERCENTAGE'),
 ('20000000-0000-0000-0000-000000000004', 'TIERED');
