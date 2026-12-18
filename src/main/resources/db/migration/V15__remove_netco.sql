-- =============================================================================
-- V15__remove_netco.sql : NetCo was not implemented (FR-15 marks it optional).
-- Removes its catalog rows — children first to satisfy the foreign keys.
-- The tiered-fee configuration keys (fee.tiered.*) stay: the TieredFee strategy
-- remains implemented and tested even without an internet biller.
-- =============================================================================

DELETE FROM fee_rules      WHERE service_id = '20000000-0000-0000-0000-000000000004';
DELETE FROM input_fields   WHERE service_id = '20000000-0000-0000-0000-000000000004';
DELETE FROM biller_services WHERE id        = '20000000-0000-0000-0000-000000000004';
DELETE FROM billers        WHERE code       = 'NETCO';
