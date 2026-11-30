CREATE TABLE webhook_endpoints (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    target_url VARCHAR(2048) NOT NULL,
    signing_secret VARCHAR(128) NOT NULL,
    active BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE webhook_events (
    id UUID PRIMARY KEY,
    endpoint_id UUID NOT NULL REFERENCES webhook_endpoints(id),
    event_type VARCHAR(120) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_webhook_events_endpoint_created
    ON webhook_events (endpoint_id, created_at DESC);

CREATE INDEX idx_webhook_events_status_created
    ON webhook_events (status, created_at);
