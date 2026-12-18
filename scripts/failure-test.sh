
#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

COMPOSE=(
  docker compose
  --env-file .env.local
  -f compose.local.yml
)

SERVICES=(
  learner:8081
  authoring:8082
  delivery:8083
  notification:8084
)

FAILED_SERVICE="${1:-delivery}"

restore() {
  echo "Restoring $FAILED_SERVICE..."
  "${COMPOSE[@]}" start "$FAILED_SERVICE"
}

trap restore EXIT

echo "Checking baseline..."
for entry in "${SERVICES[@]}"; do
  name="${entry%%:*}"
  port="${entry##*:}"

  code=$(curl -sS -o /dev/null \
    -w "%{http_code}" \
    --max-time 3 \
    "http://localhost:$port/actuator/health/readiness" \
    2>/dev/null || true)

  echo "$name: ${code:-DOWN}"
  [[ "$code" == "200" ]] || exit 1
done

echo "Stopping $FAILED_SERVICE..."
"${COMPOSE[@]}" stop "$FAILED_SERVICE"

sleep 3

failed=0

for entry in "${SERVICES[@]}"; do
  name="${entry%%:*}"
  port="${entry##*:}"

  code=$(curl -sS -o /dev/null \
    -w "%{http_code}" \
    --max-time 3 \
    "http://localhost:$port/actuator/health/readiness" \
    2>/dev/null || true)

  echo "$name: ${code:-DOWN}"

  if [[ "$name" == "$FAILED_SERVICE" ]]; then
    [[ "$code" != "200" ]] || failed=1
  else
    [[ "$code" == "200" ]] || failed=1
  fi
done

if [[ "$failed" -eq 0 ]]; then
  echo "PASS: Fault isolation verified."
else
  echo "FAIL: Unexpected service health."
  exit 1
fi
