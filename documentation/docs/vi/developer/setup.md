---
permalink: /developer/setup.html
layout: default
title: "Setup local và IntelliJ"
last_reviewed: 2026-12-21
lang: vi
ref: developer/setup
---

# Setup local và IntelliJ

Các lệnh chạy từ gốc nitrogen-backend, trừ khi ghi rõ. Hướng dẫn áp dụng cho các service learner, authoring, delivery và notification hiện có.

## Yêu cầu môi trường

| Công cụ | Khi nào cần |
|---|---|
| Git | Clone repository và làm việc theo nhánh |
| Docker Engine / Docker Desktop, Compose v2 | Chạy PostgreSQL, RabbitMQ, backend container và Testcontainers |
| JDK 21 | Chạy Maven, backend hoặc test trên máy; không bắt buộc nếu chỉ chạy toàn bộ bằng Docker |
| Bash và curl | Chạy các script local và smoke test |
| jq | Trích xuất access token khi thử Client Credentials với Keycloak |
| IntelliJ IDEA, DataGrip hoặc DBeaver | Tuỳ chọn cho phát triển và xem database |

Maven đã có Wrapper, không cần cài Maven riêng. Các lệnh dưới đây chạy từ thư mục `nitrogen-backend`, trong Bash hoặc zsh trên macOS/Linux; Windows có thể dùng WSL2.

```bash
git --version
docker version
docker compose version
java -version
```

Docker daemon phải đang chạy. Lần build đầu cần Internet để tải Maven distribution, dependency và container image.

## Setup local

### Clone và tạo cấu hình

```bash
git clone https://github.com/nitrogen-nit/nitrogen-backend.git
cd nitrogen-backend
cp .env.local.example .env.local
```

Nếu đã có `.env.local`, giữ file hiện tại và đối chiếu với `.env.local.example`, tránh ghi đè cấu hình. `.env.local` đã được loại khỏi Git.

Các giá trị mặc định dùng cho môi trường local:

```dotenv
SPRING_PROFILES_ACTIVE=web,local
NITROGEN_ENVIRONMENT=local
NITROGEN_POSTGRES_DB=nitrogen
NITROGEN_POSTGRES_USER=nitrogen
NITROGEN_POSTGRES_PASSWORD=nitrogen
NITROGEN_SERVICE_DB_PASSWORD=nitrogen
NITROGEN_RABBIT_HOST=localhost
NITROGEN_RABBIT_PORT=5672
NITROGEN_RABBIT_USER=nitrogen
NITROGEN_RABBIT_PASSWORD=nitrogen
```

`NITROGEN_POSTGRES_*` là superuser của container PostgreSQL, chỉ dùng cho init script và quản trị. Service không dùng superuser: mỗi service chạy bằng role `<service>_app` (chỉ đọc/ghi dữ liệu) và Flyway chạy bằng `<service>_owner` (tạo/sửa schema). `NITROGEN_SERVICE_DB_PASSWORD` là mật khẩu chung của các role đó khi chạy local.

`.env.local` không đặt `NITROGEN_DB_URL`, `NITROGEN_DB_USER`, `NITROGEN_DB_MIGRATION_USER` hay `NITROGEN_WEB_PORT`: các giá trị này khác nhau theo service và lấy mặc định từ `application.yml` của service (`nitrogen.service.name`, `nitrogen.service.database`, `nitrogen.service.web-port`). File `.env.local` cũ còn dòng `NITROGEN_DB_USER=nitrogen` thì xoá dòng đó, nếu không service chạy trên máy sẽ dùng superuser.

Đây là một phần của file mẫu, không thay thế toàn bộ file. Credentials mẫu chỉ dành cho local. Nếu file cũ đang trỏ tới RDS, cập nhật URL và credentials về PostgreSQL Docker trước khi chạy backend trên máy.

### Cách A: chạy toàn bộ bằng Docker

```bash
./scripts/local-up.sh
```

Script tạo `.env.local` nếu chưa có, khởi động PostgreSQL/RabbitMQ, build và chạy các service, rồi kiểm tra health endpoint và lịch sử Flyway trong database của từng service. Chạy lại lệnh này sau khi đổi code để rebuild container.

PostgreSQL chạy `scripts/postgres-init/01-create-service-databases.sh` **chỉ khi volume còn rỗng**. Script tạo:

| Database | Role owner (Flyway, DDL) | Role app (runtime, chỉ DML) |
|---|---|---|
| `learner_db` | `learner_owner` | `learner_app` |
| `authoring_db` | `authoring_owner` | `authoring_app` |
| `delivery_db` | `delivery_owner` | `delivery_app` |
| `notification_db` | `notification_owner` | `notification_app` |
| `keycloak_db` | `keycloak_owner` | — |

Role app không chạy được DDL và không role nào của service connect được database của service khác. Volume tạo trước khi có các role này không chứa chúng, nên Flyway sẽ báo lỗi đăng nhập `<service>_owner`. Nếu cần giữ dữ liệu, sao lưu rồi tạo lại database theo script. Chỉ dùng `./scripts/local-reset.sh --yes` cho dữ liệu local có thể bỏ.

Các địa chỉ mặc định:

| Service | Cổng | Swagger UI | Database |
|---|---|---|---|
| `learner` | 8081 | http://localhost:8081/swagger-ui.html | `learner_db` |
| `authoring` | 8082 | http://localhost:8082/swagger-ui.html | `authoring_db` |
| `delivery` | 8083 | http://localhost:8083/swagger-ui.html | `delivery_db` |
| `notification` | 8084 | http://localhost:8084/swagger-ui.html | `notification_db` |

OpenAPI JSON và readiness theo cùng cổng: `/v3/api-docs`, `/actuator/health/readiness`. RabbitMQ Management ở http://localhost:15672, tài khoản mẫu `nitrogen` / `nitrogen`. PostgreSQL ở `localhost:5432`.

Keycloak được khởi động riêng:

```bash
docker compose -f compose.local.yml --env-file .env.local \
  up -d keycloak
```

Keycloak chạy ở [http://localhost:8180](http://localhost:8180). Lần khởi động đầu, Keycloak nạp realm `nitrogen` từ `infra/keycloak/realms/`. Thông tin admin lấy từ `NITROGEN_KEYCLOAK_ADMIN_USERNAME` và `NITROGEN_KEYCLOAK_ADMIN_PASSWORD`.

### Cách B: chạy backend trên máy, hạ tầng bằng Docker

Cách này phù hợp khi cần debug hoặc sửa một service. Các service còn lại có thể chạy trong Compose cùng lúc, miễn là không tranh cổng.

```bash
# Nếu service đó đang chạy trong container (cách A), dừng container của nó trước.
docker compose --env-file .env.local -f compose.local.yml stop delivery

# Khởi động database và broker, chờ health check thành công.
docker compose --env-file .env.local -f compose.local.yml up -d --wait postgres rabbitmq

# Kiểm tra Java/Maven rồi chạy một service trên máy.
./mvnw -v
./scripts/run-web-dev.sh delivery
```

Script cài các thư viện trong `libs/` vào `~/.m2` rồi chạy riêng module service với profile lấy từ `SPRING_PROFILES_ACTIVE`, mặc định `web,local`. Dùng `Ctrl+C` để dừng.

Backend chạy trên máy kết nối `localhost`; backend chạy trong Compose kết nối hostname `postgres` và `rabbitmq` do Compose truyền vào. `localhost` bên trong container là chính container đó.

### Kiểm tra và quản lý môi trường

```bash
# Kiểm tra container và log.
docker compose --env-file .env.local -f compose.local.yml ps
docker compose --env-file .env.local -f compose.local.yml logs --tail=100 learner

# Chạy lại smoke test, áp dụng cả backend Docker lẫn backend trên máy.
./scripts/local-smoke.sh

# Dừng container, giữ dữ liệu PostgreSQL và RabbitMQ.
./scripts/local-down.sh
```

Nếu backend chạy trong IntelliJ hoặc terminal, dừng tiến trình đó riêng trước khi tắt hạ tầng.

Chỉ khi muốn tạo lại hoàn toàn dữ liệu local:

```bash
# XÓA volume PostgreSQL và RabbitMQ của môi trường local.
./scripts/local-reset.sh --yes
./scripts/local-up.sh
```

Reset không phải bước setup thông thường và không dùng để sửa lỗi trên database dùng chung.

## Chạy trong IntelliJ IDEA

1. Mở thư mục `nitrogen-backend` hoặc `pom.xml` dưới dạng Maven project.
2. Đặt **Project SDK** và JRE của Maven Runner thành **JDK 21**; chọn Maven Wrapper.
3. Làm theo **Cách B** ở trên để khởi động PostgreSQL và RabbitMQ, bỏ qua lệnh chạy backend bằng script nếu chạy bằng IDE.
4. Tạo Run/Debug Configuration cho main class của service cần chạy, ví dụ `vn.nitrogen.DeliveryApplication` (module `delivery`).
5. Đặt **Working directory** là thư mục gốc `nitrogen-backend` để `.env.local` được nạp.
6. Đặt **Active profiles** thành `web,local`. Nếu configuration không có trường này, dùng program argument `--spring.profiles.active=web,local`.
7. Run hoặc Debug, sau đó mở Swagger UI.

`nitrogen-defaults.yml` (thư viện `nitrogen-platform`) đã có `spring.config.import: optional:file:.env.local[.properties]`; Spring tự nạp file khi working directory đúng. Không bắt buộc cài EnvFile. Kiểm tra các environment variable trong Run Configuration nếu chúng ghi đè cấu hình local.

Nếu Maven panel trống: kiểm tra `pom.xml` không nằm trong **Maven → Ignored Files**, rồi đồng bộ lại Maven project.

## Database và migration

### Kết nối từ DataGrip / DBeaver

Tạo data source PostgreSQL và nhập giá trị tương ứng trong `.env.local`:

| Trường | Mặc định local |
|---|---|
| Host | `localhost` |
| Port | `5432` |
| Database | `learner_db`, `authoring_db`, `delivery_db`, `notification_db` |
| User | `nitrogen` (superuser, xem mọi database); `<service>_app` để xem đúng quyền của service |
| Password | `nitrogen` |
| JDBC URL | `jdbc:postgresql://localhost:5432/<service>_db` |

Chọn **Test Connection**, sau đó chọn các schema nghiệp vụ và `flyway_history` để hiển thị bảng. Không cần cài PostgreSQL trực tiếp trên máy.

Có thể vào `psql` trong container với credentials mẫu:

```bash
docker compose --env-file .env.local -f compose.local.yml exec postgres \
  psql -U nitrogen -d delivery_db
```

### Cách Flyway hoạt động

Khi khởi động với `local` hoặc `dev`, Flyway chạy migration còn thiếu trước khi Hibernate kiểm tra mapping. Trong `prod`, Flyway bị tắt trong ứng dụng; quy trình triển khai phải chạy migration riêng trước rollout.

```mermaid
sequenceDiagram
    participant Dev as Developer
    participant App as Spring Boot
    participant Flyway
    participant DB as PostgreSQL
    Dev->>App: Khởi động với web,local
    App->>Flyway: Kiểm tra migration
    Flyway->>DB: Kiểm lịch sử
    Flyway->>DB: Chạy migration còn thiếu
    Flyway->>DB: Ghi flyway_schema_history
    App->>DB: Hibernate validate mapping
    App-->>Dev: Sẵn sàng
```

Quy ước file mới:

```text
services/<service>/src/main/resources/db/migration/<module>/V<yyyyMMddHHmm>__<module>_<description>.sql
libs/nitrogen-platform/src/main/resources/db/migration/integration/...   # chạy trong database của mọi service
```

- Mỗi service có lịch sử Flyway riêng trong database của nó. Migration không được tham chiếu schema của service khác (`FlywayMigrationOwnershipTest` của từng service kiểm).
- Version phải duy nhất toàn repository (migration `integration` chạy chung với migration của mọi service); kiểm tra trùng version khi nhiều nhánh cùng thêm migration.
- Không sửa migration đã chạy trên môi trường chung; bổ sung migration mới.
- Giữ `spring.flyway.locations=classpath:db/migration` để quét các thư mục module.
- Không dùng `ddl-auto=update` để thay thế migration.
- Kiểm thử cả tạo database mới và nâng cấp từ schema cũ khi thay đổi có ảnh hưởng dữ liệu.

Kiểm tra lịch sử sau khi ứng dụng khởi động:

```sql
SELECT installed_rank, version, description, script, installed_on, success
FROM flyway_history.flyway_schema_history
ORDER BY installed_rank;
```

## Swagger và kiểm tra API

```bash
curl -fsS http://localhost:8081/actuator/health/liveness
curl -fsS http://localhost:8081/actuator/health/readiness
curl -fsS http://localhost:8081/v3/api-docs
```

Health endpoint trả JSON có `"status":"UP"` khi các thành phần tương ứng sẵn sàng. Readiness kiểm tra trạng thái ứng dụng và database; dùng smoke test để kiểm tra thêm RabbitMQ.

Thay `8081` bằng cổng của service cần kiểm tra. Mở [Swagger UI của learner](http://localhost:8081/swagger-ui.html) để xem endpoint, request và response. Contract được lưu tại [`contracts/openapi/nitrogen-api.yaml`](https://github.com/nitrogen-nit/nitrogen-backend/blob/main/contracts/openapi/nitrogen-api.yaml).

**Xác thực khi chạy local:** `SecurityConfig` mở health/info/prometheus và Swagger/OpenAPI; các request còn lại yêu cầu xác thực. Profile `local` không tự khai báo JWT, nhưng **Delivery trong `compose.local.yml` được bật Resource Server qua `SPRING_APPLICATION_JSON`**. Các service khác cần cấu hình issuer/JWKS trước khi gọi API bằng Bearer token; nếu thiếu cấu hình, request nghiệp vụ không được chấp nhận. HTTP Basic và form login đều tắt. Dùng `/actuator/health` để kiểm tra ứng dụng. Để gọi API bằng token thật, chạy Keycloak và truyền cấu hình `nitrogen.security.jwt.*` như trong [authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).

Các lớp trong package `api` là facade Java nội bộ giữa module; endpoint HTTP thuộc package `web`. Không phải mọi module API đều xuất hiện trên Swagger.

## Cấu hình và profile

Mỗi service là một artifact, kết hợp **profile vai trò** với **profile môi trường**. Cấu hình chung cho tất cả service nằm ở `libs/nitrogen-platform/src/main/resources/nitrogen-defaults.yml`:

| Profile | Ý nghĩa |
|---|---|
| `web` | Chạy HTTP API và scheduler; kéo theo `core` |
| `worker` | Vai trò consumer; kéo theo `core`, vẫn có servlet/Actuator trên cổng web + 1000 (learner `9081`, …) |
| `local` | Default kết nối local, Flyway bật, tracing tắt mặc định |
| `dev` | Endpoint và credentials từ biến môi trường, Flyway bật |
| `prod` | Secrets từ môi trường triển khai, Flyway tắt, Hibernate `validate` |

Ví dụ: `web,local`, `worker,dev`, `web,prod`. Tên nhánh Git `dev` không tự kích hoạt Spring profile `dev`.

Chạy vai trò worker trên máy, với `.env.local` và hạ tầng đã sẵn sàng:

```bash
SPRING_PROFILES_ACTIVE=worker,local ./scripts/run-web-dev.sh learner
```

Consumer xử lý nghiệp vụ phụ thuộc feature đã triển khai; bật profile không tự bổ sung các chức năng còn `TODO`.

Các biến thường cần điều chỉnh:

| Nhóm | Biến |
|---|---|
| Database | `NITROGEN_DB_URL`, `NITROGEN_DB_USER`, `NITROGEN_DB_PASSWORD`, `NITROGEN_DB_MIGRATION_USER`, `NITROGEN_DB_MIGRATION_PASSWORD`, `NITROGEN_DB_POOL_SIZE` |
| RabbitMQ | `NITROGEN_RABBIT_HOST`, `NITROGEN_RABBIT_PORT`, `NITROGEN_RABBIT_USER`, `NITROGEN_RABBIT_PASSWORD` |
| HTTP local | `NITROGEN_WEB_PORT`, `NITROGEN_RABBIT_MANAGEMENT_PORT` |
| Logs / version | `NITROGEN_LOG_LEVEL`, `NITROGEN_APPLICATION_VERSION`, `NITROGEN_ENVIRONMENT` |
| Tracing | `NITROGEN_TRACING_ENABLED`, `NITROGEN_TRACING_SAMPLING_PROBABILITY`, `NITROGEN_OTLP_ENDPOINT` |

Compose cố định host port PostgreSQL `5432` và AMQP `5672`; thay biến kết nối ứng dụng không tự đổi các port mapping này. Local không yêu cầu MinIO/S3 hay observability stack để bootstrap; chúng không nằm trong `compose.local.yml`.

Xem đầy đủ tại [Environment and secrets]({{ '/admin/environment-and-secrets.html' | relative_url }}) và [Observability]({{ '/admin/observability.html' | relative_url }}). Không đưa `.env.local`, token, private key hoặc mật khẩu môi trường chung vào Git.

## Keycloak/OIDC — setup và kiểm thử local (NIT-175)

**Trạng thái trong Git:** `./scripts/local-up.sh` chạy PostgreSQL, RabbitMQ và bốn backend; **Keycloak cần khởi động riêng**. Trong `compose.local.yml`, chỉ Delivery được bật JWT Resource Server bằng `SPRING_APPLICATION_JSON`; Learner/Authoring/Notification phải cấu hình JWT riêng khi triển khai. Cổng Keycloak `8180`, realm `nitrogen`; admin credentials nằm trong `.env.local`, không đưa lên Git.

```bash
docker compose --env-file .env.local -f compose.local.yml up -d keycloak
docker compose --env-file .env.local -f compose.local.yml ps
curl -fsS http://localhost:8180/realms/nitrogen/.well-known/openid-configuration
```

**Chú ý:** `start-dev --import-realm` bỏ qua realm đã tồn tại trong `keycloak_db`. Thay đổi `infra/keycloak/realms/nitrogen-realm.json` không tự cập nhật dữ liệu Keycloak hiện tại. Chỉ thử import ở môi trường sạch sau khi đảm bảo sao lưu dữ liệu cần thiết; không reset volume như bước setup thông thường.

### User token — PKCE

Client `nitrogen-web` dùng Authorization Code + **PKCE S256** và callback `http://localhost:5173/auth/callback`. Cần frontend hoặc callback listener đang chạy. **`scripts/local-keycloak-pkce.py` chưa được commit trong repository**; nếu có script tự tạo trên máy, quản lý riêng. Không dùng password grant. Sau khi lấy access token, dùng endpoint **có thật** trên Swagger:

```bash
TOKEN='<user-access-token>' # Chỉ lưu trong terminal; không commit hoặc log
curl -i -H "Authorization: Bearer $TOKEN" http://localhost:8083/api/v1/practice-attempts
curl -i http://localhost:8083/api/v1/practice-attempts
curl -i -H "Authorization: Bearer invalid-token" http://localhost:8083/api/v1/practice-attempts
```

Kỳ vọng: token hợp lệ đủ quyền → `200`; token thiếu hoặc không hợp lệ → `401`. Access token TTL **300 giây**; với `Jwt expired`, lấy token mới thay vì nới validation.

### Service token — Client Credentials

Lấy secret client `delivery-service` trong Keycloak Admin → realm `nitrogen` → Clients → Credentials; yêu cầu optional scope **`accounts:read`**:

```bash
read -s CLIENT_SECRET; echo
SERVICE_TOKEN="$(
  curl -fsS -X POST http://localhost:8180/realms/nitrogen/protocol/openid-connect/token \
    -d grant_type=client_credentials -d client_id=delivery-service \
    -d scope=accounts:read --data-urlencode "client_secret=$CLIENT_SECRET" |
    jq -r '.access_token'
)"
```

JWT service phải có `aud=nitrogen-learner-internal`, `azp=delivery-service`, `nitrogen_principal_type=service`, `scope=accounts:read`. Để gọi Learner, cấu hình `nitrogen.security.jwt.issuer-uri=http://localhost:8180/realms/nitrogen`, `jwk-set-uri=http://keycloak:8080/realms/nitrogen/protocol/openid-connect/certs`, `service-clients=[delivery-service]`, `service-audiences=[nitrogen-learner-internal]`. **`/internal/test-auth` không tồn tại mặc định trong repository**; chỉ gọi nếu có test controller gắn `@InternalAccountReadEndpoint` ở local, không phát hành lên staging/prod. Internal API thật thuộc NIT-178.

### Troubleshooting nhanh

| Lỗi | Kiểm tra |
|---|---|
| `401 Jwt expired` | Token TTL 300 giây; lấy token mới |
| `401` sai issuer/audience | `iss` theo URL ngoài, JWKS theo hostname Docker, `aud` theo API đích |
| `403` internal API | Thiếu scope `accounts:read` hoặc không phải service principal |
| `503` user JWT | Chưa có `AccountResolver` production; không bật claim resolver ở staging/prod |
| `404` test API | URL/controller chưa tồn tại; xem `/v3/api-docs` |
| `500` với URL không tồn tại | Kiểm tra mapping `NoResourceFoundException` trong `GlobalExceptionHandler` |
| Import realm không thay đổi | Realm đã tồn tại; `--import-realm` bỏ qua |

Xem [ADR 0005]({{ '/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}) và [Authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).
