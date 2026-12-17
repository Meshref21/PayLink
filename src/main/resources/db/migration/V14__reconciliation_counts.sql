-- =============================================================================
-- V12__reconciliation_counts.sql : summary counts and value details (FR-26)
-- =============================================================================
ALTER TABLE settlement_reports
    ADD COLUMN paylink_count     INT NOT NULL DEFAULT 0,
    ADD COLUMN settlement_count  INT NOT NULL DEFAULT 0,
    ADD COLUMN discrepancy_count INT NOT NULL DEFAULT 0;

ALTER TABLE settlement_discrepancies
    ADD COLUMN paylink_value    VARCHAR(100),
    ADD COLUMN settlement_value VARCHAR(100);
