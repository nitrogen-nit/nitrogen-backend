---
permalink: /admin/environment-and-secrets.html
layout: default
title: "Environment và secrets"
lang: vi
ref: admin/environment-and-secrets
---

# Environment và secrets

Nitrogen chạy các service được đóng gói độc lập. Mỗi service kết hợp hai nhóm profile:

| Nhóm profile | Giá trị | Mục đích |
|---|---|---|
| Chế độ chạy | `web`, `worker` | Chọn vai trò của ứng dụng. |
| Môi trường | `local`, `dev`, `prod` | Chọn nguồn cấu hình và quy tắc an toàn vận hành. |

Luôn dùng profile theo cặp:

```text
SPRING_PROFILES_ACTIVE=web,local
SPRING_PROFILES_ACTIVE=worker,dev
SPRING_PROFILES_ACTIVE=web,prod
```

Cấu hình dùng chung cho các service nằm trong
`libs/nitrogen-platform/src/main/resources/nitrogen-defaults.yml`, một file
nhiều document, mỗi document cho một profile (`web`, `worker`, `local`, `dev`,
`prod`). `application.yml` của từng service import file này và chỉ khai báo
`nitrogen.service.*` (tên, database local, cổng mặc định). Môi trường dev dùng
chung và production phải cấp endpoint và credential qua biến môi trường hoặc
secret store, **riêng cho từng service**: mỗi service có `NITROGEN_DB_URL`, user
và password riêng ([ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }})).

`web` và `worker` đều tự bật profile group `core`, nên các facade cross-module
(`@Profile("core")`) có mặt ở cả hai chế độ. Test chạy với profile `test`
(`application-test.yml` trong `libs/nitrogen-test-support`), trong đó
Testcontainers cung cấp PostgreSQL và RabbitMQ.

`nitrogen-defaults.yml` cũng import `optional:file:.env.local[.properties]`, nên
tiến trình khởi động từ gốc repository đọc trực tiếp `.env.local`.

## Hành vi của từng profile

| Profile | Flyway | Hibernate DDL | Nguồn credential | Dùng cho |
|---|---:|---|---|---|
| `local` | Bật | `validate` | `.env.local`, nếu thiếu thì dùng giá trị local an toàn trong document `local` của `nitrogen-defaults.yml` (database `nitrogen_<service>` trên localhost) | Máy của developer |
| `dev` | Bật | `validate` | GitHub Environment, AWS SSM Parameter Store hoặc biến môi trường của host | Môi trường dev dùng chung |
| `prod` | Tắt | `validate` | GitHub Environment và secret store của host production | Production |

Production tắt Flyway trong tiến trình ứng dụng. Pipeline triển khai phải chạy
migration thành một bước riêng trước khi rollout ứng dụng.

| Chế độ chạy | Cổng HTTP | Scheduler / outbox publisher | RabbitMQ listener | Health của Rabbit |
|---|---|---|---|---|
| `web` | `NITROGEN_WEB_PORT` (mặc định theo service: learner `8081`, authoring `8082`, delivery `8083`, notification `8084`) | Bật | Tắt | `NITROGEN_RABBIT_HEALTH_ENABLED` (mặc định `false`; `true` ở `local`) |
| `worker` | `NITROGEN_WORKER_PORT` (mặc định bằng cổng web + 1000, ví dụ `9081`; chỉ có actuator) | Tắt | Bật, ack thủ công | Luôn bật |

## Biến bắt buộc

Các biến này không có giá trị mặc định ngoài `local` và phải được đặt cho `dev` và `prod`.

| Tên | Loại | Ví dụ | Lưu ở | Dùng bởi |
|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Biến | `web,dev` | Biến GitHub Environment; env của service khi chạy | Bật Spring profile |
| `NITROGEN_ENVIRONMENT` | Biến | `dev` | Biến GitHub Environment; AWS SSM `/nitrogen/dev/environment`; env runtime trên Hetzner | Banner, tag metric, log, resource OpenTelemetry |
| `NITROGEN_DB_URL` | Biến | `jdbc:postgresql://db.example:5432/learner_db?sslmode=require` | Biến GitHub Environment; AWS SSM `/nitrogen/dev/db/url`; env runtime trên Hetzner | Spring datasource |
| `NITROGEN_DB_USER` | Biến | `learner_app` | Biến GitHub Environment; AWS SSM `/nitrogen/dev/db/user`; env runtime trên Hetzner | Spring datasource (role app, chỉ DML) |
| `NITROGEN_DB_PASSWORD` | Secret | — | AWS Secrets Manager hoặc SSM SecureString `/nitrogen/dev/db/password`; secret trên host Hetzner | Spring datasource |
| `NITROGEN_DB_MIGRATION_USER` | Biến | `learner_owner` | Biến GitHub Environment; env của step migration | Flyway (role owner, DDL). Không đặt thì dùng `NITROGEN_DB_USER` |
| `NITROGEN_DB_MIGRATION_PASSWORD` | Secret | — | Secret của step migration | Flyway. Không đặt thì dùng `NITROGEN_DB_PASSWORD` |
| `NITROGEN_JWT_ISSUER_URI` | Biến | `https://auth.example/realms/nitrogen` | Biến GitHub Environment; env runtime trên Hetzner | Claim `iss` chấp nhận. Bắt buộc ở dev/prod |
| `NITROGEN_JWT_JWK_SET_URI` | Biến | `https://auth.example/realms/nitrogen/protocol/openid-connect/certs` | Biến GitHub Environment; env runtime trên Hetzner | Khoá công khai kiểm chữ ký. Bắt buộc ở dev/prod |
| `NITROGEN_JWT_AUDIENCE` | Biến | `nitrogen-api` | Biến GitHub Environment | Giá trị phải có trong claim `aud`. Mặc định `nitrogen-api` |
| `NITROGEN_JWT_USER_ID_CLAIM` | Biến | `sub` | — | Claim chứa user id (UUID). Chỉ `ClaimAccountResolver` dùng (chỉ profile test, khi `allow-claim-account-resolver=true`) |
| `NITROGEN_JWT_USER_CLIENTS` | Biến | `nitrogen-web` | Biến GitHub Environment | Client (`azp`) được gửi token người dùng, phân cách bằng dấu phẩy. Mặc định `nitrogen-web` |
| `NITROGEN_JWT_SERVICE_CLIENTS` | Biến | `delivery-service` | Biến GitHub Environment | Client (`azp`) được gọi với tư cách service, phân cách bằng dấu phẩy. Mặc định `authoring-service`, `delivery-service`, `notification-service` |
| `NITROGEN_LEARNER_BASE_URL` | Biến | `http://learner.internal:8081` | Env runtime của authoring, delivery, notification | API nội bộ của learner. Bắt buộc ở dev/prod |
| `NITROGEN_LEARNER_TOKEN_URI` | Biến | `https://auth.example/realms/nitrogen/protocol/openid-connect/token` | Env runtime của authoring, delivery, notification | Nơi service xin token service. Bắt buộc ở dev/prod |
| `NITROGEN_LEARNER_CLIENT_SECRET` | Secret | — | Secret riêng của từng service | Secret của client `<service>-service`, mỗi service một giá trị. Bắt buộc ở dev/prod. Local: `NITROGEN_<SERVICE>_SERVICE_CLIENT_SECRET` trong `.env.local` |
| `NITROGEN_RABBIT_HOST` | Biến | `rabbitmq.internal` | Biến GitHub Environment; AWS SSM `/nitrogen/dev/rabbit/host`; env runtime trên Hetzner | Spring AMQP |
| `NITROGEN_RABBIT_PORT` | Biến | `5672` | Biến GitHub Environment; AWS SSM `/nitrogen/dev/rabbit/port`; env runtime trên Hetzner | Spring AMQP |
| `NITROGEN_RABBIT_USER` | Biến | `nitrogen_app` | Biến GitHub Environment; AWS SSM `/nitrogen/dev/rabbit/user`; env runtime trên Hetzner | Spring AMQP |
| `NITROGEN_RABBIT_PASSWORD` | Secret | — | AWS Secrets Manager hoặc SSM SecureString `/nitrogen/dev/rabbit/password`; secret trên host Hetzner | Spring AMQP |

Trên thực tế `NITROGEN_OTLP_ENDPOINT` cũng bắt buộc khi bật tracing ở bất kỳ đâu
ngoài máy developer, vì giá trị mặc định là `http://localhost:4318/v1/traces`.

## Biến có giá trị mặc định

| Tên | Mặc định | Local | Dev | Prod | Dùng bởi |
|---|---|---|---|---|---|
| `NITROGEN_DB_POOL_SIZE` | `10` | `5` | giá trị nhỏ, dùng chung | theo dung lượng | HikariCP |
| `NITROGEN_RABBIT_HEALTH_ENABLED` | `false` | `true` | `false` cho web | `false` cho web | Actuator health (worker bỏ qua biến này và luôn kiểm Rabbit) |
| `NITROGEN_LOG_LEVEL` | `INFO` | `INFO` | `INFO`, `DEBUG` khi cần tạm thời | `INFO` | Mức log của `vn.nitrogen` |
| `NITROGEN_APPLICATION_VERSION` | `spring.application.version` hoặc `unknown` | `local` | tag image hoặc git sha | tag release hoặc git sha | Banner, tag metric, log, resource OpenTelemetry |
| `NITROGEN_TRACING_ENABLED` | `false` | `false` | `true` | `true` | Tracing Micrometer/OpenTelemetry |
| `NITROGEN_TRACING_SAMPLING_PROBABILITY` | `0.0` | `0.0` | `1.0` | `0.1` | Tỉ lệ lấy mẫu trace |
| `NITROGEN_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | như mặc định | URL collector | URL collector | Xuất trace qua OTLP |
| `NITROGEN_WEB_PORT` | theo service, `8081`–`8084` | theo service, `8081`–`8084` | — | — | Cổng web server của JVM; Compose cố định ánh xạ 8081–8084 |
| `NITROGEN_WORKER_PORT` | theo service, `9081`–`9084` | — | — | — | Cổng server của `worker` |
| `NITROGEN_RABBIT_PREFETCH` | `10` | | | | Prefetch của listener trong worker |
| `NITROGEN_RABBIT_CONCURRENCY` | `2` | | | | Số consumer của listener trong worker |
| `NITROGEN_RABBIT_MAX_CONCURRENCY` | `8` | | | | Số consumer tối đa của listener trong worker |
| `NITROGEN_OUTBOX_PUBLISH_INTERVAL` | `PT5S` | | | | Outbox publisher (web) |
| `NITROGEN_OUTBOX_BATCH_SIZE` | `100` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_LEASE_DURATION` | `PT30S` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_CONFIRM_TIMEOUT` | `PT10S` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_MAX_RETRIES` | `8` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_RETRY_BASE_DELAY` | `PT5S` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_RETRY_MAX_DELAY` | `PT15M` | | | | Outbox publisher |
| `NITROGEN_REPLICA_MAX_STALENESS` | `PT4M` | | | | Authoring, delivery và notification hỏi lại learner khi bản sao quá hạn. Đặt khoảng thời gian lớn hơn 0 và tối đa `PT5M`. |
| `NITROGEN_REPLICA_BACKFILL_ENABLED` | `true` | | | | Các service có bản sao (profile web) chép tài khoản từ learner |
| `NITROGEN_REPLICA_BACKFILL_INTERVAL` | `PT6H` | | | | Khoảng cách giữa các lần backfill thành công |

Ý nghĩa các cấu hình outbox nằm ở [messaging]({{ '/developer/architecture/messaging.html' | relative_url }}).

## Biến tuỳ chọn khi chạy local

| Tên | Ví dụ | Dùng bởi |
|---|---|---|
| `NITROGEN_POSTGRES_DB`, `NITROGEN_POSTGRES_USER`, `NITROGEN_POSTGRES_PASSWORD` | `nitrogen` | Superuser của container PostgreSQL trong Docker Compose (init script, quản trị) |
| `NITROGEN_SERVICE_DB_PASSWORD` | `nitrogen` | Mật khẩu chung của role `<service>_owner`, `<service>_app`, `keycloak_owner` (init script, service local) |
| `NITROGEN_<ROLE>_PASSWORD` | `NITROGEN_LEARNER_APP_PASSWORD` | Ghi đè mật khẩu một role trong init script |
| `NITROGEN_WEB_SCHEME` | `http` | URL khởi động do `WebStartupReporter` ghi log; `open-browser-when-ready.sh` |
| `NITROGEN_WEB_HOST` | `localhost` | Như trên |
| `NITROGEN_RABBIT_MANAGEMENT_PORT` | `15672` | Cổng host của RabbitMQ Management UI |
| `NITROGEN_KEYCLOAK_VERSION` | `26.5.6` | Tag image Keycloak trong `compose.local.yml` |
| `NITROGEN_KEYCLOAK_OWNER_PASSWORD` | `NITROGEN_SERVICE_DB_PASSWORD`, rồi `nitrogen` | Mật khẩu Keycloak gửi cho role `keycloak_owner`. Container Postgres khởi tạo role bằng `NITROGEN_SERVICE_DB_PASSWORD`, nên hai giá trị phải khớp trừ khi đã đổi mật khẩu role trong PostgreSQL. |
| `NITROGEN_KEYCLOAK_ADMIN_USERNAME` | rỗng | Tài khoản admin bootstrap của Keycloak local (`KC_BOOTSTRAP_ADMIN_USERNAME`) |
| `NITROGEN_KEYCLOAK_ADMIN_PASSWORD` | rỗng | Mật khẩu admin bootstrap của Keycloak local |
| `NITROGEN_HIBERNATE_SQL_LOG_LEVEL` | `WARN` | Mức log `org.hibernate.SQL` ở `local` |
| `NITROGEN_DOCKER_OTLP_ENDPOINT` | `http://host.docker.internal:4318/v1/traces` | Endpoint OTLP cho container backend trong Compose |

## Quy trình local

```bash
./scripts/local-up.sh
./scripts/local-smoke.sh
./scripts/local-down.sh
```

| Script | Việc làm |
|---|---|
| `local-up.sh` | Tạo `.env.local` từ file mẫu nếu chưa có, khởi động PostgreSQL 18 và RabbitMQ Management, build và chạy learner, authoring, delivery, notification, khởi động ba worker nhận event tài khoản rồi chạy smoke test khi các container sẵn sàng |
| `local-smoke.sh` | Kiểm tra PostgreSQL và RabbitMQ, liveness/readiness của backend, `/actuator/info`, migration Flyway thành công, bảng bản sao và consumer đang nghe trên các queue tài khoản |
| `local-down.sh` | Dừng Compose stack |
| `local-reset.sh --yes` | Dừng stack và xoá volume PostgreSQL, RabbitMQ |
| `run-web-dev.sh <service>` | Chạy một service trên máy: `./scripts/run-web-dev.sh delivery`; cài các thư viện reactor cần thiết trước (profile lấy từ `SPRING_PROFILES_ACTIVE`, mặc định `web,local`) |
| `open-browser-when-ready.sh [path]` | Chờ readiness rồi mở trình duyệt (mặc định `/swagger-ui.html`, cổng 8081; đặt `NITROGEN_WEB_PORT` cho service khác) |

Cổng PostgreSQL, RabbitMQ và backend chỉ bind vào `127.0.0.1`. RabbitMQ
Management mặc định ở `http://localhost:15672`. Xem [setup local]({{ '/developer/setup.html' | relative_url }}) để khởi động Keycloak và cấu hình secret cho các client đồng bộ tài khoản.

## Cấu hình chạy trong IntelliJ

- Working directory: gốc repository, để `spring.config.import` của ứng dụng đọc được `.env.local`.
- Active profiles: `web,local`.

Khởi động PostgreSQL và RabbitMQ trước (ví dụ `docker compose -f
compose.local.yml up -d postgres rabbitmq`). Log khởi động in URL của backend khi
web server đã chạy.

## Cô lập theo service

Compose local dùng một container PostgreSQL nhưng mỗi service có database và hai role riêng do `scripts/postgres-init` tạo: `<service>_owner` sở hữu database và chạy Flyway, `<service>_app` chỉ có `SELECT/INSERT/UPDATE/DELETE` qua default privileges của owner. Role app không chạy được DDL; không role nào connect được database của service khác (`REVOKE ALL ON DATABASE ... FROM PUBLIC`). `DatabaseRoleTest` của từng service kiểm các quyền này trên PostgreSQL thật. Ở môi trường dùng chung, cấp theo cùng mô hình: `NITROGEN_DB_USER` là role app, `NITROGEN_DB_MIGRATION_USER` là role owner, mật khẩu riêng cho từng role. Không export một `NITROGEN_DB_URL` chung cho mọi tiến trình service local.

Khi chạy trực tiếp bằng JVM hoặc IDE, working directory quyết định việc import `.env.local` tuỳ chọn. Kiểm tra các giá trị cũ của `NITROGEN_DB_URL` hoặc `NITROGEN_WEB_PORT` không ghi đè mặc định của từng service.

## Dev dùng chung trên AWS

Nơi lưu khuyến nghị cho thiết lập học tập hiện tại:

| Loại | Nơi lưu |
|---|---|
| Giá trị không nhạy cảm | Biến của GitHub Environment `development` hoặc tham số String trong AWS SSM |
| Password/token | AWS Secrets Manager hoặc SSM SecureString |
| Xoay vòng password RDS | Xoay qua AWS rồi cập nhật secret runtime của ứng dụng |

Profile `dev` yêu cầu cấp đủ mọi endpoint và credential, không có giá trị dự
phòng trỏ về localhost.

## Kết nối Keycloak Admin API

Các biến sau thuộc process learner. Secret của `learner-service` không dùng chung với client account replica hay tài khoản bootstrap của Keycloak.

| Biến | Mục đích |
|---|---|
| `NITROGEN_KEYCLOAK_ADMIN_REALM_URL` | Base URL Admin API của realm. |
| `NITROGEN_KEYCLOAK_ADMIN_TOKEN_URI` | Token endpoint để `ServiceTokenInterceptor` lấy service token. |
| `NITROGEN_KEYCLOAK_ADMIN_CLIENT_SECRET` | Secret của client `learner-service`, cung cấp từ secret store. |
| `nitrogen.keycloak-admin.sync-interval` | Fixed delay job sync, mặc định `PT5S`. |

Cả ba biến môi trường được tham chiếu ở profile dev/prod. Compose local đặt hai URL trong mạng Docker và lấy secret từ `NITROGEN_LEARNER_SERVICE_CLIENT_SECRET`. Xem [setup Keycloak Admin]({{ '/developer/setup.html' | relative_url }}#keycloak-admin-client) cho local và [luồng đồng bộ]({{ '/developer/services/identity.html' | relative_url }}#admin-accounts) cho retry/lease.

## Production

Với production trên Hetzner hoặc máy ảo khác, giữ secret runtime trên host hoặc
trong secret store của nền tảng. GitHub Actions chỉ truyền metadata triển khai và
các secret cần để xác thực với host. Container ứng dụng nhận đúng các tên biến
trong hợp đồng này.

Không commit `.env.local`, file `.pem` sao chép, password database, password
broker, AWS key, SSH key hay Sonar token.
