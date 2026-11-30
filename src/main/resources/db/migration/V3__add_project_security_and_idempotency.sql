CREATE TABLE projects (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

INSERT INTO projects (id, name, created_at)
VALUES ('00000000-0000-0000-0000-000000000001', 'Legacy project', CURRENT_TIMESTAMP);

CREATE TABLE project_api_keys (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES projects(id),
    lookup_id VARCHAR(32) NOT NULL UNIQUE,
    key_hash BYTEA NOT NULL,
    hash_version SMALLINT NOT NULL,
    name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT chk_project_api_key_hash CHECK (octet_length(key_hash) = 32),
    CONSTRAINT chk_project_api_key_hash_version CHECK (hash_version > 0)
);

CREATE INDEX idx_project_api_keys_project_created
    ON project_api_keys (project_id, created_at DESC);

ALTER TABLE webhook_endpoints
    ADD COLUMN project_id UUID;

UPDATE webhook_endpoints
SET project_id = '00000000-0000-0000-0000-000000000001';

ALTER TABLE webhook_endpoints
    ALTER COLUMN project_id SET NOT NULL,
    ADD CONSTRAINT fk_webhook_endpoints_project
        FOREIGN KEY (project_id) REFERENCES projects(id),
    ADD CONSTRAINT uq_webhook_endpoints_project_id UNIQUE (project_id, id);

CREATE INDEX idx_webhook_endpoints_project_created
    ON webhook_endpoints (project_id, created_at DESC);

ALTER TABLE webhook_events
    ADD COLUMN project_id UUID,
    ADD COLUMN idempotency_key VARCHAR(255),
    ADD COLUMN request_fingerprint BYTEA;

UPDATE webhook_events event
SET project_id = endpoint.project_id
FROM webhook_endpoints endpoint
WHERE endpoint.id = event.endpoint_id;

ALTER TABLE webhook_events
    DROP CONSTRAINT webhook_events_endpoint_id_fkey,
    ALTER COLUMN project_id SET NOT NULL,
    ADD CONSTRAINT fk_webhook_events_project
        FOREIGN KEY (project_id) REFERENCES projects(id),
    ADD CONSTRAINT fk_webhook_events_project_endpoint
        FOREIGN KEY (project_id, endpoint_id)
        REFERENCES webhook_endpoints(project_id, id),
    ADD CONSTRAINT uq_webhook_events_project_idempotency
        UNIQUE (project_id, idempotency_key),
    ADD CONSTRAINT chk_webhook_events_idempotency_key
        CHECK (idempotency_key IS NULL OR length(idempotency_key) BETWEEN 1 AND 255),
    ADD CONSTRAINT chk_webhook_events_idempotency_pair
        CHECK ((idempotency_key IS NULL) = (request_fingerprint IS NULL)),
    ADD CONSTRAINT chk_webhook_events_request_fingerprint
        CHECK (request_fingerprint IS NULL OR octet_length(request_fingerprint) = 32);

CREATE INDEX idx_webhook_events_project_created
    ON webhook_events (project_id, created_at DESC);
