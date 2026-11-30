# Reliable Webhooks

A Java and Spring Boot service for registering webhook endpoints and delivering events reliably.

## Current milestone

- Register webhook endpoints with generated signing secrets
- Accept and persist webhook events
- Inspect accepted events
- Manage the PostgreSQL schema with Flyway
- Expose OpenAPI documentation and health endpoints

The asynchronous delivery worker, retries, and delivery history will follow in the next milestone.

## Architecture

The project starts as a modular monolith organized by feature:

```text
src/main/java/dev/ibrahim/webhooks
├── endpoint     # Webhook endpoint registration
├── event        # Event publishing and inspection
└── shared       # Shared HTTP error handling
```

PostgreSQL is initially both the system of record and the source of pending work. A message broker will only be introduced when delivery requirements justify it.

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

The response contains a generated `signingSecret`. Store it securely because outgoing webhook requests will use it to create HMAC signatures.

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

Inspect an accepted event:

```bash
curl http://localhost:8080/api/v1/events/REPLACE_WITH_EVENT_ID
```

New events currently remain in the `PENDING` state. The next milestone will claim and deliver them asynchronously.

## Roadmap

- Database-backed delivery worker
- HMAC-signed HTTP requests
- Retry scheduling with exponential backoff and jitter
- Delivery-attempt history
- Idempotency keys
- Rate limiting and dead-letter handling
- Metrics, traces, and load-test results
