-- =============================================================================
-- V12__refund_requests.sql : FR-27 customer refund request on a Completed payment.
-- The customer submits a request with a reason; a Support Employee reviews it.
-- Approval moves the payment COMPLETED -> REFUNDED, credits the total back to the
-- customer's available balance with a REFUND ledger entry and writes audit rows.
-- =============================================================================

CREATE TABLE refund_requests (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id  UUID         NOT NULL REFERENCES payments (id),
    customer_id UUID         NOT NULL REFERENCES users (id),
    reason      VARCHAR(500) NOT NULL,
    status      VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by UUID REFERENCES users (id),
    reviewed_at TIMESTAMPTZ,
    review_note VARCHAR(500)
);

CREATE INDEX idx_refund_requests_payment ON refund_requests (payment_id);
CREATE INDEX idx_refund_requests_status ON refund_requests (status);

-- At most one open request per payment; rejected requests allow a fresh one.
CREATE UNIQUE INDEX uq_refund_requests_pending_payment
    ON refund_requests (payment_id) WHERE status = 'PENDING';
