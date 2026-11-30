#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
ENV_FILE="$ROOT_DIR/.demo/demo.env"

if [[ -f "$ENV_FILE" ]]; then
  docker compose --env-file "$ENV_FILE" --profile demo --profile observability \
    down --volumes --remove-orphans
else
  echo "No .demo/demo.env file found; nothing to clean up."
fi
rm -f "$ROOT_DIR/observability/prometheus/metrics-token"
