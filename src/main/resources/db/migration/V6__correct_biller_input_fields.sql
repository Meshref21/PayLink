-- Align the seeded AquaCo and NetCo identifiers with the requirements.
INSERT INTO input_fields (service_id, name, type, required, validation_pattern) VALUES
    ('20000000-0000-0000-0000-000000000002', 'meterNumber', 'TEXT', TRUE, '^[0-9]{8,12}$');

UPDATE input_fields
SET name = 'lineId'
WHERE service_id = '20000000-0000-0000-0000-000000000004'
  AND name = 'subscriberId';
