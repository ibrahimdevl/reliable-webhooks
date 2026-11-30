# Reliable Webhooks

[![CI](https://github.com/ibrahimdevl/reliable-webhooks/actions/workflows/ci.yml/badge.svg)](https://github.com/ibrahimdevl/reliable-webhooks/actions/workflows/ci.yml)

A Java and Spring Boot service for registering webhook endpoints and delivering events reliably.

## Features

- Register webhook endpoints with generated signing secrets
- Accept and persist webhook events
- Claim due events safely across multiple application instances
- Deliver events asynchronously over HTTP
- Sign outgoing requests with HMAC-SHA256
- Retry transient failures with exponential backoff and jitter
- Recover work when a worker lease expires
- Inspect event state and delivery-attempt history
- Manage the PostgreSQL schema with Flyway
- Expose OpenAPI documentation and health endpoints

## Architecture

The project is a modular monolith organized by feature:

```text
src/main/java/dev/ibrahim/webhooks
├── endpoint     # Webhook endpoint registration
├── event        # Event publishing and inspection
├── delivery     # Claiming, HTTP delivery, signatures, retries, and history
└── shared       # Shared validation, configuration, and HTTP errors
```

PostgreSQL is both the system of record and the durable work queue. Workers claim due rows with `FOR UPDATE SKIP LOCKED`, commit the claim, and then perform network I/O without holding database locks. Claim tokens prevent a stale worker from overwriting a newer result after its lease expires.

Delivery is **at least once**. A receiver can accept a request immediately before the sender crashes, so receivers should deduplicate requests using the stable `X-Webhook-Id` value.

## Technology

- Java 21
- Spring Boot 4.2
- PostgreSQL
- Flyway
- Maven
- Docker Compose
- springdoc-openapi

## Local development

Start PostgreSQL:

```bash
docker compose up -d
```

Run the application:

```bash
mvn spring-boot:run
```

The default database configuration can be overridden with `DATABASE_URL`, `DATABASE_USERNAME`, and `DATABASE_PASSWORD`.

OpenAPI UI: <http://localhost:8080/docs>

Health endpoint: <http://localhost:8080/actuator/health>

Private, loopback, link-local, and multicast webhook targets are rejected by default. For local development only, permit a receiver on a private address with:

```bash
WEBHOOKS_SECURITY_ALLOW_PRIVATE_TARGETS=true mvn spring-boot:run
```

Production deployments should also enforce outbound network restrictions at the infrastructure layer.

## API walkthrough

Register an endpoint:

```bash
curl --request POST http://localhost:8080/api/v1/endpoints \
  --header 'Content-Type: application/json' \
  --data '{
    "name": "Order service",
    "targetUrl": "https://example.com/webhooks/orders"
  }'
```

The response contains a generated `signingSecret`. Store it securely because it is required to verify outgoing webhook signatures.

Publish an event using the endpoint ID:

```bash
curl --request POST http://localhost:8080/api/v1/events \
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

Inspect the event and its delivery attempts:

```bash
curl http://localhost:8080/api/v1/events/REPLACE_WITH_EVENT_ID
curl http://localhost:8080/api/v1/events/REPLACE_WITH_EVENT_ID/deliveries
```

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

The suite includes deterministic unit tests for signatures and retry timing, an in-process HTTP receiver test, and PostgreSQL integration tests for state transitions and concurrent claiming. Docker is required for the Testcontainers tests; those tests are skipped when Docker is unavailable locally and run in GitHub Actions.

## Roadmap

- Idempotency keys for event publication
- Endpoint secret rotation
- Per-endpoint rate limiting
- Dead-letter replay controls
- Metrics, traces, and load-test results
