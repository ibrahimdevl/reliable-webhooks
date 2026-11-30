ALTER TABLE webhook_events
    ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN locked_until TIMESTAMPTZ,
    ADD COLUMN claim_token UUID,
    ADD COLUMN delivered_at TIMESTAMPTZ,
    ADD COLUMN last_error VARCHAR(1000);

ALTER TABLE webhook_events
    ADD CONSTRAINT chk_webhook_events_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'RETRY_SCHEDULED', 'DELIVERED', 'FAILED')),
    ADD CONSTRAINT chk_webhook_events_attempt_count
        CHECK (attempt_count >= 0);

DROP INDEX idx_webhook_events_status_created;

CREATE INDEX idx_webhook_events_due
    ON webhook_events (next_attempt_at, created_at)
    WHERE status IN ('PENDING', 'RETRY_SCHEDULED');

CREATE INDEX idx_webhook_events_expired_leases
    ON webhook_events (locked_until)
    WHERE status = 'PROCESSING';

CREATE TABLE webhook_delivery_attempts (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES webhook_events(id),
    attempt_number INTEGER NOT NULL,
    claim_token UUID NOT NULL,
    status VARCHAR(32) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    http_status INTEGER,
    error_message VARCHAR(1000),
    next_attempt_at TIMESTAMPTZ,
    CONSTRAINT uq_webhook_delivery_attempt UNIQUE (event_id, attempt_number),
    CONSTRAINT chk_delivery_attempt_number CHECK (attempt_number > 0),
    CONSTRAINT chk_delivery_attempt_status
        CHECK (status IN ('IN_PROGRESS', 'SUCCEEDED', 'RETRY_SCHEDULED', 'FAILED', 'ABANDONED'))
);

CREATE INDEX idx_delivery_attempts_event
    ON webhook_delivery_attempts (event_id, attempt_number);
