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
└── shared       # Shared validation, configuration, and HTTP errors
```

PostgreSQL is both the system of record and the durable work queue. Workers claim due rows with `FOR UPDATE SKIP LOCKED`, commit the claim, and then perform network I/O without holding database locks. Claim tokens prevent a stale worker from overwriting a newer result after its lease expires.

Delivery is **at least once**. A receiver can accept a request immediately before the sender crashes, so receivers should deduplicate requests using the stable `X-Webhook-Id` value.

## Technology

- Java 21
- Spring Boot 4.2
- Spring Security opaque bearer authentication
- PostgreSQL
- Flyway
- Maven
- Docker Compose
- Testcontainers
- springdoc-openapi

## Local development

Start PostgreSQL:

```bash
docker compose up -d
```

Generate local security secrets and run the application:

```bash
export WEBHOOKS_API_KEY_PEPPER="$(openssl rand -base64 48)"
export WEBHOOKS_ADMIN_TOKEN="$(openssl rand -hex 32)"
mvn spring-boot:run
```

`WEBHOOKS_API_KEY_PEPPER` protects stored API-key hashes and is required. Changing it invalidates existing keys. Keep both values in a secret manager outside local development.

The database configuration can be overridden with `DATABASE_URL`, `DATABASE_USERNAME`, and `DATABASE_PASSWORD`.

OpenAPI UI: <http://localhost:8080/docs>

Health endpoint: <http://localhost:8080/actuator/health>

Private, loopback, link-local, and multicast webhook targets are rejected by default. For local development only, set `WEBHOOKS_SECURITY_ALLOW_PRIVATE_TARGETS=true`. Production deployments should also enforce outbound network restrictions at the infrastructure layer.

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

## Testing

Run the complete test suite:

```bash
mvn verify
```

The suite includes cryptographic unit tests, API authentication and project-isolation tests, concurrent idempotency tests, an in-process HTTP receiver, and PostgreSQL integration tests for delivery state and concurrent claiming. Docker is required for Testcontainers tests; those tests run in GitHub Actions and skip when Docker is unavailable locally.

## Roadmap

- API-key and endpoint-secret rotation
- Per-project and per-endpoint rate limiting
- Dead-letter replay controls
- Audit logs
- Metrics, traces, and load-test results
