#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."
source scripts/local-common.sh

# Chạy một service trên máy (ngoài Docker):
#   scripts/run-web-dev.sh learner
# PostgreSQL/RabbitMQ lấy từ `scripts/local-up.sh` hoặc compose. Database và cổng
# mặc định theo service (application.yml của service), không lấy từ .env.local.
SERVICE="${1:-}"
require_service "${SERVICE}"

create_env_if_missing
load_env_file

# Cài các thư viện vào ~/.m2 trước, rồi chạy riêng module service: spring-boot:run
# trên cả reactor sẽ cố chạy cả thư viện (không có main class).
# Bỏ JaCoCo cùng với test khi chuẩn bị chạy local: install vẫn đi qua verify.
./mvnw -q -pl "services/${SERVICE}" -am -DskipTests -Djacoco.skip=true install
exec ./mvnw -f "services/${SERVICE}/pom.xml" spring-boot:run \
  -Dspring-boot.run.profiles="${SPRING_PROFILES_ACTIVE:-web,local}"
