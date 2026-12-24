#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
source scripts/local-common.sh

ensure_docker
create_env_if_missing
load_env_file

compose up -d --build postgres rabbitmq
wait_for_container_health postgres 120
wait_for_container_health rabbitmq 120

compose up -d --build "${NITROGEN_SERVICES[@]}"
for service in "${NITROGEN_SERVICES[@]}"; do
  wait_for_container_health "${service}" 240
done

compose up -d "${NITROGEN_WORKER_SERVICES[@]/%/-worker}"
for service in "${NITROGEN_WORKER_SERVICES[@]}"; do
  wait_for_container_health "${service}-worker" 240
done

scripts/local-smoke.sh

for service in "${NITROGEN_SERVICES[@]}"; do
  echo "${service} is ready at http://localhost:$(service_port "${service}")"
done
echo "RabbitMQ Management UI is ready at http://localhost:${NITROGEN_RABBIT_MANAGEMENT_PORT:-15672}"
