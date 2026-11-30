# Architecture

## Components

```mermaid
flowchart LR
    Client[API client] -->|Bearer API key| API[Spring Boot API]
    Admin[Administrator] -->|Admin bearer token| API
    API --> Security[Opaque key authentication]
    API --> DB[(PostgreSQL)]
    Worker[Delivery worker] -->|SKIP LOCKED claims| DB
    Worker -->|Signed HTTP POST| Receiver[Webhook receiver]
    Receiver -. deduplicates .-> EventId[X-Webhook-Id]
    API --> Metrics[Prometheus metrics]
    Worker --> Metrics
    API --> Traces[OpenTelemetry traces]
    Worker --> Traces
    Metrics --> Grafana[Grafana]
    Traces --> Tempo[Tempo]
```

PostgreSQL is both the system of record and the durable delivery queue. API instances and worker instances can scale independently as long as they share PostgreSQL.

## Trust boundaries

- Public clients can reach only the API port.
- PostgreSQL, Prometheus, Tempo, and the OpenTelemetry collector belong on private networks.
- Project identity comes from the authenticated API key, never request parameters.
- Outbound webhook traffic crosses into receiver-controlled infrastructure.
- Production deployments need network egress controls in addition to application URL validation.

## Idempotent publication

```mermaid
sequenceDiagram
    participant C as Client
    participant A as API
    participant D as PostgreSQL
    C->>A: POST /events + Idempotency-Key
    A->>D: INSERT ... ON CONFLICT DO NOTHING
    alt first request
        D-->>A: inserted event
        A-->>C: 202, replayed=false
    else identical replay
        D-->>A: existing fingerprint
        A-->>C: 202, same event, replayed=true
    else conflicting replay
        D-->>A: different fingerprint
        A-->>C: 409 Conflict
    end
```

## Delivery and retry

```mermaid
sequenceDiagram
    participant W as Worker
    participant D as PostgreSQL
    participant R as Receiver
    W->>D: SELECT due events FOR UPDATE SKIP LOCKED
    W->>D: Mark PROCESSING, create attempt, commit
    W->>R: HMAC-signed POST
    alt HTTP 2xx
        W->>D: Mark DELIVERED
    else retryable response or transport error
        W->>D: Persist RETRY_SCHEDULED + backoff
    else permanent response or attempts exhausted
        W->>D: Mark FAILED
    end
```

Delivery is at least once. A crash after the receiver accepts a request but before the success transaction commits can produce a duplicate. Receivers should deduplicate with `X-Webhook-Id`.

## Lease recovery

Each claim has a token and expiration. A stale worker cannot complete an event after another worker reclaims it. Expired leases become `ABANDONED`; eligible events return to `RETRY_SCHEDULED`, while exhausted events become `FAILED`.
