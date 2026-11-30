# Reliable Webhooks

[![CI](https://github.com/ibrahimdevl/reliable-webhooks/actions/workflows/ci.yml/badge.svg)](https://github.com/ibrahimdevl/reliable-webhooks/actions/workflows/ci.yml)

A Java and Spring Boot service for registering webhook endpoints and delivering events reliably.

## Features

- Isolate endpoints, events, and delivery history by project
- Authenticate API requests with hash-only API keys
- Publish events idempotently under concurrent requests
- Claim due events safely across multiple application instances
- Deliver events asynchronously over HTTP
- Sign outgoing requests with HMAC-SHA256
- Retry transient failures with exponential backoff and jitter
- Recover work when a worker lease expires
- Export low-cardinality Prometheus metrics and OpenTelemetry traces
- Emit structured JSON logs with trace and span correlation
- Provision a Grafana delivery-operations dashboard
- Manage the PostgreSQL schema with Flyway
- Expose secured OpenAPI documentation and public health endpoints

## Architecture

The project is a modular monolith organized by feature:

```text
src/main/java/dev/ibrahim/webhooks
├── project      # Project provisioning and initial API keys
├── security     # Bearer authentication and project principals
├── endpoint     # Project-owned webhook endpoints
├── event        # Idempotent event publishing and inspection
├── delivery     # Claiming, HTTP delivery, signatures, retries, and history
├── observability # Metrics, traces, queue gauges, and telemetry contracts
└── shared       # Shared validation, configuration, and HTTP errors
```

PostgreSQL is both the system of record and the durable work queue. Workers claim due rows with `FOR UPDATE SKIP LOCKED`, commit the claim, and then perform network I/O without holding database locks. Claim tokens prevent a stale worker from overwriting a newer result after its lease expires.

Delivery is **at least once**. A receiver can accept a request immediately before the sender crashes, so receivers should deduplicate requests using the stable `X-Webhook-Id` value.

## Technology

- Java 21
- Spring Boot 4.2
- Spring Security opaque bearer authentication
- Micrometer, Prometheus, and OpenTelemetry
- Grafana and Tempo
- PostgreSQL
- Flyway
- Maven
- Docker Compose
- Testcontainers
- springdoc-openapi

## Quick start: free local demo

Requirements: Docker Compose, `curl`, `jq`, and `openssl`.

Run the complete containerized demo:

```bash
./scripts/demo.sh
```

The script generates mode-`0600` local credentials, builds the non-root application and demo receiver images, starts PostgreSQL, provisions a project and endpoint, verifies an HMAC-signed delivery, checks persisted attempt history, and confirms idempotent replay. It never prints credentials or signing secrets.

Keep the full observability stack running for review:

```bash
./scripts/demo.sh --observability --keep
```

Local URLs:

- API and Swagger UI: <http://localhost:8080/docs>
- Liveness: <http://localhost:8080/actuator/health/liveness>
- Readiness: <http://localhost:8080/actuator/health/readiness>
- Demo receiver: <http://localhost:8090/status>
- Grafana: <http://localhost:3000>
- Prometheus: <http://localhost:9090>

Cleanup:

```bash
./scripts/cleanup-demo.sh
```

Generated credentials remain under ignored `.demo/` files and must never be committed. Private webhook targets are enabled only for the local demo receiver. Production deployments must keep private-target protection enabled and enforce network egress policy.

## Manual local development

Copy `.env.example` to `.env`, replace every placeholder with a random value, and run:

```bash
docker compose --env-file .env up --build --wait
```

To run from Maven instead, start only PostgreSQL and export the required database and security variables before `mvn spring-boot:run`.

## API walkthrough

Provision a project and its initial API key with the administrator token:

```bash
curl --request POST http://localhost:8080/api/v1/projects \
  --header "Authorization: Bearer $WEBHOOKS_ADMIN_TOKEN" \
  --header 'Content-Type: application/json' \
  --data '{
    "name": "Demo project",
    "apiKeyName": "Local development"
  }'
```

The plaintext `apiKey` is returned once. The database stores only its lookup selector and HMAC-SHA256 hash.

Set the returned value for the remaining examples:

```bash
export RELIABLE_WEBHOOKS_API_KEY="rwk_live_REPLACE_WITH_RETURNED_KEY"
```

Register an endpoint:

```bash
curl --request POST http://localhost:8080/api/v1/endpoints \
  --header "Authorization: Bearer $RELIABLE_WEBHOOKS_API_KEY" \
  --header 'Content-Type: application/json' \
  --data '{
    "name": "Order service",
    "targetUrl": "https://example.com/webhooks/orders"
  }'
```

The response contains a generated `signingSecret`. This secret authenticates outgoing webhook requests and is separate from the project API key.

Publish an event using the endpoint ID and a stable idempotency key:

```bash
curl --request POST http://localhost:8080/api/v1/events \
  --header "Authorization: Bearer $RELIABLE_WEBHOOKS_API_KEY" \
  --header 'Idempotency-Key: create-order-ORD-123' \
  --header 'Content-Type: application/json' \
  --data '{
    "endpointId": "REPLACE_WITH_ENDPOINT_ID",
    "eventType": "order.created",
    "payload": {
      "orderId": "ORD-123",
      "amount": 49.99
    }
  }'
```

Repeating the same project, key, and request returns the original event with `Idempotency-Replayed: true`. Reusing the key with a different request returns HTTP 409.

Inspect the event and its delivery attempts:

```bash
curl --header "Authorization: Bearer $RELIABLE_WEBHOOKS_API_KEY" \
  http://localhost:8080/api/v1/events/REPLACE_WITH_EVENT_ID

curl --header "Authorization: Bearer $RELIABLE_WEBHOOKS_API_KEY" \
  http://localhost:8080/api/v1/events/REPLACE_WITH_EVENT_ID/deliveries
```

Cross-project resource IDs return HTTP 404 to avoid revealing whether another project owns a resource.

## API security model

- Project API keys use the format `rwk_live_<selector>_<secret>`.
- The selector supports indexed lookup; the full credential is never stored.
- Credentials are hashed with HMAC-SHA256 and a server-side pepper.
- Authentication is stateless and uses the standard bearer header.
- Project IDs come only from the authenticated principal, never request data.
- Project creation requires the separate administrator token.
- API keys and endpoint signing secrets have separate purposes.

## Observability

The application exports Prometheus metrics, OpenTelemetry traces, and structured JSON logs. Prometheus scraping requires the dedicated metrics bearer token; project and administrator credentials cannot scrape metrics.

Create the local Prometheus token file, set a Grafana password, and start the observability profile:

```bash
printf '%s' "$WEBHOOKS_METRICS_TOKEN" > observability/prometheus/metrics-token
export GRAFANA_ADMIN_PASSWORD="$(openssl rand -hex 24)"
docker compose --profile observability up -d
```

Local services:

- Grafana: <http://localhost:3000>
- Prometheus: <http://localhost:9090>
- OTLP HTTP collector: <http://localhost:4318>

The provisioned **Reliable Webhooks - Delivery Operations** dashboard shows delivery outcomes, success ratio, latency percentiles, retry and failure reasons, queue depth, oldest ready-event age, authentication failures, polling failures, and stale completions. Grafana links to Tempo for trace inspection.

Scrape metrics directly with:

```bash
curl --header "Authorization: Bearer $WEBHOOKS_METRICS_TOKEN" \
  http://localhost:8080/actuator/prometheus
```

Useful metric families include:

- `webhooks_delivery_attempts_total`
- `webhooks_delivery_attempt_duration_seconds`
- `webhooks_delivery_queue_depth`
- `webhooks_delivery_queue_oldest_age_seconds`
- `webhooks_worker_poll_seconds`
- `webhooks_authentication_attempts_total`

Metrics use only bounded labels such as outcome, reason, status class, and queue state. Event, endpoint, project, target, and event-type values never become Prometheus labels. Traces may contain event and endpoint IDs as restricted correlation attributes.

JSON logs include stable fields such as `event_id`, `attempt_number`, `delivery_outcome`, `failure_reason`, `http_status`, `trace_id`, and `span_id`. Telemetry excludes payloads, API keys, signing secrets, signatures, idempotency keys, claim tokens, and complete target URLs.

Configure production tracing with `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`, sampling with `MANAGEMENT_TRACING_SAMPLING_PROBABILITY`, and environment tagging with `DEPLOYMENT_ENVIRONMENT`. Restrict access to Prometheus, Grafana, Tempo, and the collector in production.

## Outgoing request contract

The delivery body has this shape:

```json
{
  "id": "EVENT_ID",
  "type": "order.created",
  "createdAt": "2026-11-30T08:00:00Z",
  "data": {
    "orderId": "ORD-123",
    "amount": 49.99
  }
}
```

Each request includes:

```text
X-Webhook-Id: EVENT_ID
X-Webhook-Event: order.created
X-Webhook-Timestamp: UNIX_SECONDS
X-Webhook-Signature: sha256=HEX_DIGEST
```

To verify a request:

1. Decode the endpoint secret with Base64 URL decoding.
2. Build the signed bytes as the UTF-8 timestamp, a period, and the exact request-body bytes.
3. Calculate HMAC-SHA256 with the decoded secret.
4. Compare the hexadecimal digest with `X-Webhook-Signature` using a constant-time comparison.
5. Reject timestamps outside the receiver's allowed replay window.

## Retry behavior

- HTTP `2xx`: delivered
- HTTP `408`, `429`, and `5xx`: retried
- Other HTTP responses: permanently failed
- Connection errors and timeouts: retried
- Default maximum: 5 attempts
- Default backoff: 5 seconds, doubling up to 5 minutes, with 20% jitter

Delivery settings are configurable under `webhooks.delivery` or through the environment variables documented in `application.yaml`.

## Container releases

Stable tags such as `v0.1.0` trigger the release workflow. It verifies the source, builds a non-root image, blocks unresolved critical vulnerabilities, runs the full containerized smoke test, publishes versioned tags to GitHub Container Registry, and creates a GitHub release with a Trivy report, CycloneDX SBOM, image digest, and checksums.

```bash
docker pull ghcr.io/ibrahimdevl/reliable-webhooks:0.1.0
docker pull ghcr.io/ibrahimdevl/reliable-webhooks@sha256:REPLACE_WITH_RELEASE_DIGEST
```

Use immutable digests for deployment and rollback. The first package publication may require the repository owner to set the GHCR package visibility to public in GitHub package settings.

## Project documentation

- [Architecture and delivery guarantees](docs/architecture.md)
- [Local and production deployment](docs/deployment.md)
- [Operations and rollback runbook](docs/runbook.md)
- [Portfolio recording guide](docs/recording-guide.md)
- [Postman collection](postman/reliable-webhooks.postman_collection.json)

## Testing

Run the complete test suite:

```bash
mvn verify
```

The suite includes cryptographic unit tests, API authentication and project-isolation tests, concurrent idempotency tests, an in-process HTTP receiver, and PostgreSQL integration tests for delivery state and concurrent claiming. Docker is required for Testcontainers tests; those tests run in GitHub Actions and skip when Docker is unavailable locally.

Run the release-path smoke test with:

```bash
./scripts/demo.sh --ci
```

Pull requests also validate Compose and Postman files, build the hardened image, verify its non-root user, scan it with Trivy, and run the complete API-to-receiver demo.

## Roadmap

- API-key and endpoint-secret rotation
- Per-project and per-endpoint rate limiting
- Dead-letter replay controls
- Audit logs
- SLO-based alert rules and load-test results
