# Operations runbook

## Startup and readiness

The application runs Flyway before accepting traffic and Hibernate validates the migrated schema. Readiness includes PostgreSQL; liveness does not, which prevents database outages from causing restart loops.

- Liveness: `/actuator/health/liveness`
- Readiness: `/actuator/health/readiness`
- Prometheus: `/actuator/prometheus` with the metrics bearer token

Expected startup order: PostgreSQL healthy, Flyway complete, application ready, workers polling.

## Key signals

Monitor:

- ready queue depth and oldest ready-event age;
- delivery success ratio and p95/p99 duration;
- retries and permanent failures by bounded reason;
- expired leases and stale completions;
- worker poll errors;
- authentication failure rate;
- database connection-pool saturation.

Use `event_id`, `attempt_number`, `trace_id`, and `span_id` to correlate logs, traces, and database records. Telemetry must not contain credentials, signing secrets, signatures, idempotency keys, or payloads.

## Common incidents

### PostgreSQL unavailable

1. Confirm database health and network connectivity.
2. Stop routing new traffic while readiness is down.
3. Do not restart-loop healthy application containers.
4. Restore database service, then verify Flyway history and queue gauges.

### Receiver outage or elevated retries

1. Group failures by bounded reason and HTTP status class.
2. Check whether failures affect one external receiver or all egress.
3. Verify DNS and network policy without weakening private-address protections.
4. Allow persisted backoff to recover; do not manually duplicate events.

### Stuck processing events

1. Check expired-lease gauge and worker poll errors.
2. Verify at least one worker is polling.
3. Wait one lease duration for automatic recovery.
4. Investigate repeated crashes before increasing lease duration.

### Telemetry unavailable

Delivery continues if Prometheus, Grafana, Tempo, or the collector is down. Restore telemetry separately and verify that application logs remain available.

## Scaling and shutdown

Multiple workers coordinate through `FOR UPDATE SKIP LOCKED`. Increase instances gradually and monitor database load and destination rate limits. Graceful shutdown waits up to 35 seconds. Interrupted work remains leased and is retried after lease recovery, preserving at-least-once delivery.

## Secret rotation

- Rotate administrator and metrics tokens through configuration and restart affected instances.
- Rotating `WEBHOOKS_API_KEY_PEPPER` invalidates every project API key. Treat it as a coordinated credential migration, not routine rotation.
- Endpoint signing-secret rotation is not implemented. Signing secrets are currently recoverable in PostgreSQL; restrict database access and document this limitation.

## Database backup and migrations

Take a verified backup before deploying a new Flyway migration. Flyway migrations are forward-only. Do not blindly run an older image against a newer schema. Prefer a forward fix. Restore a backup only as a coordinated recovery because it discards writes made after the backup.

## Rollback

1. Identify the previous known-good GHCR digest from the GitHub release.
2. Verify that no incompatible migration was introduced.
3. Set `APP_IMAGE` to the immutable previous digest.
4. Redeploy and wait for readiness.
5. Run `scripts/smoke-test.sh` against the restored version.
6. If the schema is incompatible, stop and prepare a forward fix instead of forcing the old application to start.

Local rollback example:

```bash
APP_IMAGE=ghcr.io/ibrahimdevl/reliable-webhooks@sha256:PREVIOUS_DIGEST \
  docker compose --env-file .demo/demo.env up -d --no-build --wait app
```
