-- =============================================================================
-- V6__task2_fee_income_and_meter_pattern.sql
-- 1. Allow platform-level FEE_INCOME ledger entries with NULL wallet_id so
--    customer wallet balances (sum of CREDIT - DEBIT per wallet_id) stay exact.
-- 2. Allow both mock-biller meter numbers (EL-1001) and 8-12 digit meter numbers
--    on ElectroCo's meterNumber input field validation_pattern.
-- =============================================================================

ALTER TABLE ledger_entries
    ALTER COLUMN wallet_id DROP NOT NULL;

UPDATE input_fields
SET validation_pattern = '^(EL-[0-9]{4}|[0-9]{8,12})$'
WHERE service_id = '20000000-0000-0000-0000-000000000001'
  AND name = 'meterNumber';
