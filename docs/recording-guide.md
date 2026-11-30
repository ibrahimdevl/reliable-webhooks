# Portfolio recording guide

Target length: three to five minutes.

## Before recording

1. Close windows that contain credentials or personal data.
2. Disable shell command tracing and terminal history for the recording shell.
3. Run `./scripts/cleanup-demo.sh` if an older demo exists.
4. Start screen recording before running the demo.

## Suggested flow

1. Show the README architecture and explain that PostgreSQL is the durable queue.
2. Run:
   ```bash
   ./scripts/demo.sh --observability --keep
   ```
3. Highlight the final smoke-test line. It proves project provisioning, signed delivery, persisted attempt history, and idempotent replay without displaying credentials.
4. Open Swagger UI at <http://localhost:8080/docs>.
5. Open Grafana at <http://localhost:3000> and show the delivery dashboard.
6. Open one Tempo trace and explain the API, worker, and outbound HTTP boundaries.
7. Show the Testcontainers integration tests and the green GitHub Actions run.
8. End with the roadmap and repository URL.

## Safety

Do not display `.demo/demo.env`, API keys, administrator or metrics tokens, endpoint signing secrets, authorization headers, or raw webhook payloads. Crop or redact any accidental secret before publishing.

## Cleanup

```bash
./scripts/cleanup-demo.sh
```
