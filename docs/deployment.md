# Deployment

## Free local deployment

```mermaid
flowchart TB
    Browser[Browser / Postman / demo script]
    subgraph Docker[Docker Compose network]
        App[Reliable Webhooks container\nnon-root, read-only]
        DB[(PostgreSQL)]
        Receiver[Demo receiver]
        Prom[Prometheus]
        Collector[OpenTelemetry Collector]
        Tempo[Tempo]
        Grafana[Grafana]
    end
    Browser -->|127.0.0.1:8080| App
    Browser -->|127.0.0.1:3000| Grafana
    App --> DB
    App --> Receiver
    Prom --> App
    App --> Collector --> Tempo
    Grafana --> Prom
    Grafana --> Tempo
```

Run the complete signed-delivery demo:

```bash
./scripts/demo.sh --observability --keep
```

The script generates local-only credentials in `.demo/demo.env` with mode `0600`, creates the Prometheus token file, starts the stack, and verifies provisioning, signature validation, delivery state, attempt history, and idempotent replay.

Cleanup:

```bash
./scripts/cleanup-demo.sh
```

## Container image

Tagged releases publish:

```text
ghcr.io/ibrahimdevl/reliable-webhooks:<version>
ghcr.io/ibrahimdevl/reliable-webhooks:<major>.<minor>
ghcr.io/ibrahimdevl/reliable-webhooks:latest
```

Prefer an immutable digest for repeatable deployments:

```bash
docker pull ghcr.io/ibrahimdevl/reliable-webhooks@sha256:REPLACE_WITH_DIGEST
```

The runtime image uses UID/GID `10001`, drops Linux capabilities in Compose, enables `no-new-privileges`, and runs with a read-only root filesystem and writable `/tmp` tmpfs.

## Generic production topology

```mermaid
flowchart LR
    Internet --> TLS[HTTPS load balancer]
    TLS --> App[Application containers]
    App --> DB[(Managed PostgreSQL\nprivate network)]
    App -->|restricted egress| Receivers[Webhook receivers]
    App --> Collector[Private telemetry collector]
    Registry[GHCR immutable digest] --> App
```

Production requirements:

- Inject database credentials, API-key pepper, administrator token, and metrics token from a secret manager.
- Keep PostgreSQL and management systems off the public internet.
- Enforce outbound network restrictions against private ranges and cloud metadata services.
- Back up PostgreSQL before applying new Flyway migrations.
- Use `/actuator/health/liveness` for restart decisions and `/actuator/health/readiness` for traffic routing.
- Set a shutdown grace period longer than the application's 35-second shutdown phase.
- Deploy by image digest rather than `latest`.

No paid cloud account is required to build, test, publish, or demonstrate this project.
