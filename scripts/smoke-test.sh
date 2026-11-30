#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:8080}"
RECEIVER_CONTROL_URL="${RECEIVER_CONTROL_URL:-http://127.0.0.1:8090}"
WEBHOOK_TARGET_URL="${WEBHOOK_TARGET_URL:-http://demo-receiver:8090/webhooks}"
ADMIN_TOKEN="${WEBHOOKS_ADMIN_TOKEN:?WEBHOOKS_ADMIN_TOKEN is required}"

for command in curl jq openssl; do
  command -v "$command" >/dev/null 2>&1 || {
    echo "Required command is missing: $command" >&2
    exit 1
  }
done

request_json() {
  local method="$1"
  local url="$2"
  local token="$3"
  local body="$4"
  shift 4
  curl --silent --show-error --fail-with-body \
    --request "$method" "$url" \
    --header "Authorization: Bearer $token" \
    --header 'Content-Type: application/json' \
    "$@" \
    --data "$body"
}

project_body=$(jq -nc '{name:"Demo project",apiKeyName:"Demo key"}')
project_response=$(request_json POST "$BASE_URL/api/v1/projects" "$ADMIN_TOKEN" "$project_body")
api_key=$(jq -er '.apiKey' <<<"$project_response")
project_id=$(jq -er '.projectId' <<<"$project_response")

endpoint_body=$(jq -nc --arg url "$WEBHOOK_TARGET_URL" '{name:"Demo receiver",targetUrl:$url}')
endpoint_response=$(request_json POST "$BASE_URL/api/v1/endpoints" "$api_key" "$endpoint_body")
endpoint_id=$(jq -er '.id' <<<"$endpoint_response")
signing_secret=$(jq -er '.signingSecret' <<<"$endpoint_response")

configure_body=$(jq -nc --arg secret "$signing_secret" '{signingSecret:$secret}')
curl --silent --show-error --fail-with-body \
  --request POST "$RECEIVER_CONTROL_URL/configure" \
  --header 'Content-Type: application/json' \
  --data "$configure_body" >/dev/null

idempotency_key="demo-$(date +%s)-$(openssl rand -hex 4)"
event_body=$(jq -nc --arg endpoint "$endpoint_id" '{
  endpointId:$endpoint,
  eventType:"order.created",
  payload:{orderId:"ORD-DEMO-123",amount:49.99}
}')
headers_file=$(mktemp)
trap 'rm -f "$headers_file"' EXIT
first_response=$(curl --silent --show-error --fail-with-body \
  --dump-header "$headers_file" \
  --request POST "$BASE_URL/api/v1/events" \
  --header "Authorization: Bearer $api_key" \
  --header "Idempotency-Key: $idempotency_key" \
  --header 'Content-Type: application/json' \
  --data "$event_body")
event_id=$(jq -er '.id' <<<"$first_response")

delivered=false
for _ in $(seq 1 30); do
  event_response=$(curl --silent --show-error --fail-with-body \
    --header "Authorization: Bearer $api_key" \
    "$BASE_URL/api/v1/events/$event_id")
  if [[ "$(jq -r '.status' <<<"$event_response")" == "DELIVERED" ]]; then
    delivered=true
    break
  fi
  sleep 1
done
[[ "$delivered" == true ]] || {
  echo "Event was not delivered within 30 seconds" >&2
  exit 1
}

receiver_status=$(curl --silent --show-error --fail-with-body "$RECEIVER_CONTROL_URL/status")
jq -e --arg event "$event_id" '.received == true and .verified == true and .eventId == $event' \
  <<<"$receiver_status" >/dev/null

deliveries=$(curl --silent --show-error --fail-with-body \
  --header "Authorization: Bearer $api_key" \
  "$BASE_URL/api/v1/events/$event_id/deliveries")
jq -e 'length == 1 and .[0].status == "SUCCEEDED"' <<<"$deliveries" >/dev/null

replay_headers=$(mktemp)
trap 'rm -f "$headers_file" "$replay_headers"' EXIT
replay_response=$(curl --silent --show-error --fail-with-body \
  --dump-header "$replay_headers" \
  --request POST "$BASE_URL/api/v1/events" \
  --header "Authorization: Bearer $api_key" \
  --header "Idempotency-Key: $idempotency_key" \
  --header 'Content-Type: application/json' \
  --data "$event_body")
replay_id=$(jq -er '.id' <<<"$replay_response")
[[ "$replay_id" == "$event_id" ]] || {
  echo "Idempotent replay returned a different event" >&2
  exit 1
}
grep -qi '^Idempotency-Replayed: true' "$replay_headers" || {
  echo "Replay response did not include Idempotency-Replayed: true" >&2
  exit 1
}

printf 'Smoke test passed: project=%s endpoint=%s event=%s status=DELIVERED signature=verified replay=true\n' \
  "$project_id" "$endpoint_id" "$event_id"
