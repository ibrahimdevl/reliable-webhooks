#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
DEMO_DIR="$ROOT_DIR/.demo"
ENV_FILE="$DEMO_DIR/demo.env"
OBSERVABILITY=false
CLEANUP=false
IMAGE_OVERRIDE=""

usage() {
  cat <<'USAGE'
Usage: ./scripts/demo.sh [--observability] [--ci] [--keep] [--image IMAGE]

  --observability  Start Prometheus, Tempo, OpenTelemetry Collector, and Grafana.
  --ci             Clean up containers and volumes when the script exits.
  --keep           Keep the stack running after the smoke test (default locally).
  --image IMAGE    Use an existing application image instead of building it.
USAGE
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --observability) OBSERVABILITY=true ;;
    --ci) CLEANUP=true ;;
    --keep) CLEANUP=false ;;
    --image)
      shift
      IMAGE_OVERRIDE="${1:?--image requires a value}"
      ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown argument: $1" >&2; usage >&2; exit 1 ;;
  esac
  shift
done

for command in docker curl jq openssl; do
  command -v "$command" >/dev/null 2>&1 || {
    echo "Required command is missing: $command" >&2
    exit 1
  }
done
docker compose version >/dev/null

umask 077
mkdir -p "$DEMO_DIR"
postgres_password=$(openssl rand -hex 24)
api_key_pepper=$(openssl rand -base64 48 | tr -d '\n')
admin_token=$(openssl rand -hex 32)
metrics_token=$(openssl rand -hex 32)
grafana_password=$(openssl rand -hex 24)
otel_sdk_disabled=true
if [[ "$OBSERVABILITY" == true ]]; then
  otel_sdk_disabled=false
fi

cat >"$ENV_FILE" <<EOF
POSTGRES_PASSWORD=$postgres_password
WEBHOOKS_API_KEY_PEPPER=$api_key_pepper
WEBHOOKS_ADMIN_TOKEN=$admin_token
WEBHOOKS_METRICS_TOKEN=$metrics_token
GRAFANA_ADMIN_PASSWORD=$grafana_password
WEBHOOKS_SECURITY_ALLOW_PRIVATE_TARGETS=true
OTEL_SDK_DISABLED=$otel_sdk_disabled
DEPLOYMENT_ENVIRONMENT=demo
APP_IMAGE=${IMAGE_OVERRIDE:-reliable-webhooks:local}
EOF
printf '%s' "$metrics_token" >"$ROOT_DIR/observability/prometheus/metrics-token"
chmod 600 "$ENV_FILE" "$ROOT_DIR/observability/prometheus/metrics-token"

compose=(docker compose --env-file "$ENV_FILE" --profile demo)
if [[ "$OBSERVABILITY" == true ]]; then
  compose+=(--profile observability)
fi

cleanup() {
  local exit_code=$?
  if [[ $exit_code -ne 0 ]]; then
    echo "Demo failed. Recent application logs:" >&2
    "${compose[@]}" logs --tail 100 app demo-receiver >&2 || true
  fi
  if [[ "$CLEANUP" == true ]]; then
    "${compose[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
    rm -f "$ROOT_DIR/observability/prometheus/metrics-token"
  fi
  exit "$exit_code"
}
trap cleanup EXIT

if [[ -n "$IMAGE_OVERRIDE" ]]; then
  "${compose[@]}" build demo-receiver
  "${compose[@]}" up --detach --no-build --wait
else
  "${compose[@]}" up --detach --build --wait
fi

export WEBHOOKS_ADMIN_TOKEN="$admin_token"
export BASE_URL="http://127.0.0.1:8080"
export RECEIVER_CONTROL_URL="http://127.0.0.1:8090"
export WEBHOOK_TARGET_URL="http://demo-receiver:8090/webhooks"
"$ROOT_DIR/scripts/smoke-test.sh"

if [[ "$OBSERVABILITY" == true ]]; then
  echo "Grafana is available at http://127.0.0.1:3000 (user: admin)."
  echo "The generated password is stored in .demo/demo.env with mode 0600."
fi
if [[ "$CLEANUP" == false ]]; then
  echo "The demo stack is still running. Stop it with:"
  echo "docker compose --env-file .demo/demo.env --profile demo down --volumes"
fi
