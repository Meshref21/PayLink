CREATE TABLE message_templates (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type VARCHAR(16) NOT NULL CHECK (event_type IN ('COMPLETED', 'FAILED')),
    channel    VARCHAR(10) NOT NULL CHECK (channel IN ('SMS', 'PUSH', 'EMAIL')),
    subject    VARCHAR(255),
    body       TEXT NOT NULL,
    active     BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_message_templates_event_channel UNIQUE (event_type, channel)
);

INSERT INTO message_templates (event_type, channel, subject, body) VALUES
    ('COMPLETED', 'SMS', NULL,
     'PayLink payment {reference} to {biller} completed. Amount: {amount} EGP.'),
    ('FAILED', 'SMS', NULL,
     'PayLink payment {reference} to {biller} failed. Amount: {amount} EGP. Reason: {reason}'),
    ('COMPLETED', 'PUSH', 'Payment completed',
     'Payment {reference} to {biller} completed. Amount: {amount} EGP.'),
    ('FAILED', 'PUSH', 'Payment failed',
     'Payment {reference} to {biller} failed. Amount: {amount} EGP. Reason: {reason}'),
    ('COMPLETED', 'EMAIL', 'Payment completed',
     'Payment {reference} to {biller} completed. Amount: {amount} EGP.'),
    ('FAILED', 'EMAIL', 'Payment failed',
     'Payment {reference} to {biller} failed. Amount: {amount} EGP. Reason: {reason}');

ALTER TABLE notifications DROP CONSTRAINT notifications_status_check;
ALTER TABLE notifications ALTER COLUMN status TYPE VARCHAR(16);
UPDATE notifications SET status = 'DELIVERED' WHERE status = 'SENT';
UPDATE notifications SET status = 'UNDELIVERED' WHERE status = 'FAILED';
ALTER TABLE notifications ADD CONSTRAINT notifications_status_check
    CHECK (status IN ('PENDING', 'DELIVERED', 'UNDELIVERED'));
ALTER TABLE notifications ADD COLUMN event_type VARCHAR(16)
    CHECK (event_type IS NULL OR event_type IN ('COMPLETED', 'FAILED'));
ALTER TABLE notifications ADD COLUMN recipient VARCHAR(255) NOT NULL DEFAULT '';
ALTER TABLE notifications ADD COLUMN message_template_id UUID
    REFERENCES message_templates (id);
ALTER TABLE notifications ADD COLUMN last_error TEXT;

CREATE INDEX idx_notifications_status_created_at ON notifications (status, created_at);
