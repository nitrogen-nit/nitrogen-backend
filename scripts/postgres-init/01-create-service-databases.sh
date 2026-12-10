#!/usr/bin/env bash
# Database và role riêng cho từng service (ADR 0004, NIT-156).
#
# Chạy bởi docker-entrypoint-initdb.d của image postgres, MỘT lần khi volume còn
# rỗng, với superuser $POSTGRES_USER. Volume cũ không tự chạy lại: dùng
# ./scripts/local-reset.sh --yes.
#
# Mỗi service <svc> có:
#   <svc>_db     database, owner là <svc>_owner
#   <svc>_owner  chạy Flyway (DDL); sở hữu mọi schema/bảng của service
#   <svc>_app    runtime của service: chỉ SELECT/INSERT/UPDATE/DELETE, không DDL
# Không role nào của service CONNECT được database của service khác.
#
# keycloak_db do keycloak_owner sở hữu (Keycloak tự chạy migration của nó).
#
# Mật khẩu: NITROGEN_<SVC>_OWNER_PASSWORD, NITROGEN_<SVC>_APP_PASSWORD,
# NITROGEN_KEYCLOAK_OWNER_PASSWORD nếu có; nếu không thì NITROGEN_SERVICE_DB_PASSWORD
# (mặc định "nitrogen", chỉ dùng cho local).
set -euo pipefail

SERVICES=(learner authoring delivery notification)
DEFAULT_PASSWORD="${NITROGEN_SERVICE_DB_PASSWORD:-nitrogen}"

run_psql() {
  psql -v ON_ERROR_STOP=1 --no-psqlrc --username "${POSTGRES_USER}" "$@"
}

# role_password <role>  →  NITROGEN_<ROLE>_PASSWORD hoặc mật khẩu mặc định
role_password() {
  local variable="NITROGEN_${1^^}_PASSWORD"
  printf '%s' "${!variable:-${DEFAULT_PASSWORD}}"
}

# create_database <database> <owner>
create_database() {
  run_psql --dbname "${POSTGRES_DB}" \
    -v db="$1" -v owner="$2" -v owner_password="$(role_password "$2")" <<'SQL'
CREATE ROLE :"owner" LOGIN PASSWORD :'owner_password';
CREATE DATABASE :"db" OWNER :"owner";
-- Mặc định PUBLIC được CONNECT/TEMP vào mọi database: thu lại, chỉ cấp đích danh.
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT, TEMPORARY ON DATABASE :"db" TO :"owner";
SQL
}

for service in "${SERVICES[@]}"; do
  db="${service}_db"
  owner="${service}_owner"
  app="${service}_app"

  echo "nitrogen: creating ${db} (${owner}, ${app})"
  create_database "${db}" "${owner}"

  run_psql --dbname "${POSTGRES_DB}" \
    -v db="${db}" -v app="${app}" -v app_password="$(role_password "${app}")" <<'SQL'
CREATE ROLE :"app" LOGIN PASSWORD :'app_password';
GRANT CONNECT ON DATABASE :"db" TO :"app";
SQL

  # Default privileges lưu theo từng database nên phải chạy khi đã connect vào
  # chính database đó. Không có IN SCHEMA: áp cho mọi schema, bảng, sequence mà
  # owner tạo về sau (Flyway chạy bằng owner).
  run_psql --dbname "${db}" -v owner="${owner}" -v app="${app}" <<'SQL'
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
ALTER DEFAULT PRIVILEGES FOR ROLE :"owner"
  GRANT USAGE ON SCHEMAS TO :"app";
ALTER DEFAULT PRIVILEGES FOR ROLE :"owner"
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"app";
ALTER DEFAULT PRIVILEGES FOR ROLE :"owner"
  GRANT USAGE, SELECT ON SEQUENCES TO :"app";
SQL
done

echo "nitrogen: creating keycloak_db (keycloak_owner)"
create_database keycloak_db keycloak_owner
