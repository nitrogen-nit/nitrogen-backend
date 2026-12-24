#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
source scripts/local-common.sh

ensure_docker
ensure_curl
load_env_file

# Superuser của container (kiểm Flyway history ở mọi database).
POSTGRES_USER="${NITROGEN_POSTGRES_USER:-nitrogen}"
POSTGRES_DB="${NITROGEN_POSTGRES_DB:-nitrogen}"
POSTGRES_PASSWORD="${NITROGEN_POSTGRES_PASSWORD:-nitrogen}"

postgres_ready() {
  compose exec -T postgres pg_isready -U "${POSTGRES_USER}" -d "${POSTGRES_DB}" >/dev/null
}

rabbit_ready() {
  compose exec -T rabbitmq rabbitmq-diagnostics -q ping >/dev/null
}

# postgres_query <database> <sql>
postgres_query() {
  compose exec -T \
    -e PGPASSWORD="${POSTGRES_PASSWORD}" \
    postgres \
    psql -v ON_ERROR_STOP=1 -U "${POSTGRES_USER}" -d "$1" -tAc "$2"
}

http_status_up() {
  local body
  body="$(curl -fsS "$1")"
  grep -q '"status":"UP"' <<< "${body}"
}

http_ok() {
  curl -fsS "$1" >/dev/null
}

flyway_history_exists() {
  local result
  result="$(postgres_query "$1" "SELECT to_regclass('flyway_history.flyway_schema_history') IS NOT NULL;" | tr -d '[:space:]')"
  [[ "${result}" == "t" ]]
}

flyway_migrations_successful() {
  local failed_count
  failed_count="$(postgres_query "$1" "SELECT COUNT(*) FROM flyway_history.flyway_schema_history WHERE success IS NOT TRUE;" | tr -d '[:space:]')"
  [[ "${failed_count}" == "0" ]]
}

flyway_has_sql_migrations() {
  local migration_count
  migration_count="$(postgres_query "$1" "SELECT COUNT(*) FROM flyway_history.flyway_schema_history WHERE type = 'SQL' AND success IS TRUE;" | tr -d '[:space:]')"
  [[ "${migration_count}" -gt 0 ]]
}

# Queue tài khoản của service có worker đang nghe.
account_queue_consumed() {
  compose exec -T rabbitmq rabbitmqctl -q list_queues name consumers \
    | awk -v queue="$1.known-users.v1" '$1 == queue && $2 > 0 {found = 1} END {exit !found}'
}

known_users_exists() {
  local result
  result="$(postgres_query "$1" "SELECT to_regclass('replica.known_users') IS NOT NULL;" | tr -d '[:space:]')"
  [[ "${result}" == "t" ]]
}

retry_until "PostgreSQL connection" 120 postgres_ready
retry_until "RabbitMQ readiness" 120 rabbit_ready
for service in "${NITROGEN_SERVICES[@]}"; do
  base_url="http://localhost:$(service_port "${service}")"
  database="$(service_database "${service}")"

  retry_until "${service} liveness" 180 http_status_up "${base_url}/actuator/health/liveness"
  retry_until "${service} readiness" 180 http_status_up "${base_url}/actuator/health/readiness"
  retry_until "${service} Flyway history table" 120 flyway_history_exists "${database}"
  retry_until "${service} Flyway successful migrations" 120 flyway_migrations_successful "${database}"
  retry_until "${service} Flyway SQL migrations" 120 flyway_has_sql_migrations "${database}"
  retry_until "${service} info endpoint" 120 http_ok "${base_url}/actuator/info"
done

for service in "${NITROGEN_WORKER_SERVICES[@]}"; do
  retry_until "${service} account replica table" 60 known_users_exists "$(service_database "${service}")"
  retry_until "${service} account event consumer" 120 account_queue_consumed "${service}"
done
