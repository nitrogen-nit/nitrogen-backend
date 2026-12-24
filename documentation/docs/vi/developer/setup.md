---
permalink: /developer/setup.html
layout: default
title: "Setup local và IntelliJ"
last_reviewed: 2026-12-25
lang: vi
ref: developer/setup
---

# Setup local và IntelliJ

Các lệnh chạy từ gốc repository `nitrogen-backend`, trừ khi có ghi chú khác. Hướng dẫn áp dụng cho các service `learner`, `authoring`, `delivery` và `notification`.

## Yêu cầu môi trường

| Công cụ | Khi nào cần |
|---|---|
| Git | Clone repository và làm việc theo nhánh |
| Docker Engine / Docker Desktop, Compose v2 | Chạy PostgreSQL, RabbitMQ, Keycloak, container backend và Testcontainers |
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

Script tạo `.env.local` nếu chưa có, khởi động PostgreSQL và RabbitMQ, build và chạy cả bốn web service, rồi khởi động worker cho authoring, delivery và notification. Script chạy smoke test sau khi các container sẵn sàng. Chạy lại lệnh này sau khi đổi code để build lại container.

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

Để đăng nhập hoặc gọi API yêu cầu xác thực, khởi động thêm Keycloak theo hướng dẫn bên dưới.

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

# Chạy lại smoke test khi cả bốn web service và các worker nhận event tài khoản đang chạy.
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

Health endpoint trả JSON có `"status":"UP"` khi các thành phần tương ứng sẵn sàng. Readiness kiểm tra trạng thái ứng dụng và database. Smoke test kiểm tra thêm RabbitMQ, lịch sử Flyway, bảng bản sao và consumer đang nghe trên ba queue tài khoản.

Thay `8081` bằng cổng của service cần kiểm tra. Mở [Swagger UI của learner](http://localhost:8081/swagger-ui.html) để xem endpoint, request và response. Contract được lưu tại `contracts/openapi/nitrogen-api.yaml`.

Với profile `local`, mỗi service đã có cấu hình JWT resource server. Issuer là `http://localhost:8180/realms/nitrogen`. Tiến trình chạy trên máy tải JWKS từ `localhost:8180`, còn service trong Compose tải từ `keycloak:8080` qua mạng Docker. Health, info, Prometheus, Swagger và hai endpoint đăng ký của learner mở công khai. Xem [xác thực và phân quyền]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).

Các lớp trong package `api` là facade Java nội bộ giữa module; endpoint HTTP thuộc package `web`. Không phải mọi module API đều xuất hiện trên Swagger.

## Cấu hình và profile

Mỗi service là một artifact, kết hợp **profile vai trò** với **profile môi trường**. Cấu hình chung cho tất cả service nằm ở `libs/nitrogen-platform/src/main/resources/nitrogen-defaults.yml`:

| Profile | Ý nghĩa |
|---|---|
| `web` | Chạy HTTP API và scheduler; kéo theo `core` |
| `worker` | Chạy listener RabbitMQ và Actuator trên cổng worker. Compose chạy worker nhận event tài khoản cho authoring (`9082`), delivery (`9083`) và notification (`9084`) trong mạng Docker. |
| `local` | Default kết nối local, Flyway bật, tracing tắt mặc định |
| `dev` | Endpoint và credentials từ biến môi trường, Flyway bật |
| `prod` | Secrets từ môi trường triển khai, Flyway tắt, Hibernate `validate` |

Ví dụ: `web,local`, `worker,dev`, `web,prod`. Tên nhánh Git `dev` không tự kích hoạt Spring profile `dev`.

Chạy vai trò worker trên máy, với `.env.local` và hạ tầng đã sẵn sàng:

```bash
SPRING_PROFILES_ACTIVE=worker,local ./scripts/run-web-dev.sh delivery
```

Profile xác định vai trò tiến trình; chỉ bật những consumer cần thiết và theo dõi health check cùng logs.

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

## Xác thực OIDC với Keycloak

Nitrogen sử dụng Keycloak làm OpenID Connect Provider và Spring Security OAuth2 Resource Server để kiểm tra access token. Đọc [ADR 0005]({{ '/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}) để hiểu mô hình principal, phạm vi audience và chính sách quyền.

### Khởi động Keycloak

Sau khi chuẩn bị `.env.local` và khởi động PostgreSQL, chạy:

```bash
docker compose --env-file .env.local -f compose.local.yml up -d keycloak
curl --retry 10 --retry-connrefused -fsS http://localhost:8180/realms/nitrogen/.well-known/openid-configuration
```

Trang quản trị ở `http://localhost:8180`; tài khoản quản trị lấy từ các biến `NITROGEN_KEYCLOAK_ADMIN_*`. Realm `nitrogen` được nạp từ `infra/keycloak/realms/` lúc khởi tạo. **Import không ghi đè realm đã tồn tại**; để áp dụng thay đổi trên hệ thống đang dùng, cập nhật cấu hình qua quy trình quản trị Keycloak, không reset volume có dữ liệu.

### Cấu hình client cho bản sao tài khoản

Trong Keycloak Admin Console, mở realm `nitrogen`, lấy secret của từng client tại **Clients → Credentials** và điền vào biến tương ứng trong `.env.local`.

| Client | Biến local |
|---|---|
| `authoring-service` | `NITROGEN_AUTHORING_SERVICE_CLIENT_SECRET` |
| `delivery-service` | `NITROGEN_DELIVERY_SERVICE_CLIENT_SECRET` |
| `notification-service` | `NITROGEN_NOTIFICATION_SERVICE_CLIENT_SECRET` |

Khởi động lại tiến trình chạy trên máy hoặc chạy `docker compose --env-file .env.local -f compose.local.yml up -d authoring delivery notification` để áp dụng cấu hình cho stack đang chạy. Mỗi tiến trình web dùng secret để lấy token có scope `accounts:read` khi cần điền hoặc làm mới bản sao từ learner. Thiếu secret có thể khiến người dùng nhận `503 SERVICE_UNAVAILABLE` khi bản sao chưa có hoặc đã quá hạn.

### Token và hồ sơ người dùng

Client công khai `nitrogen-web` dùng Authorization Code với **PKCE S256** và chuyển hướng về `http://localhost:5173/auth/callback`. Chạy web client hoặc OIDC callback listener tại địa chỉ này để đổi code và `code_verifier` lấy access token.

Realm yêu cầu email đã xác minh và trỏ SMTP tới `mailpit:1025`. File Compose chưa có service Mailpit. Để thử luồng xác minh qua email, cấu hình máy chủ SMTP mà Keycloak kết nối được. Để thử API local, tạo người dùng thử có email, đánh dấu email đã xác minh trong Keycloak Admin Console rồi đăng nhập bằng tài khoản đó.

Lưu access token vào biến shell `TOKEN`, gọi learner trước rồi gọi delivery:

```bash
curl -fsS -H "Authorization: Bearer $TOKEN" \
  http://localhost:8081/api/v1/me

curl -fsS -H "Authorization: Bearer $TOKEN" \
  http://localhost:8083/api/v1/practice-attempts

curl -i http://localhost:8083/api/v1/practice-attempts
```

Request đầu tạo hoặc đọc hồ sơ. Hai request đã xác thực trả `200` khi thành công. Request cuối trả `401` vì thiếu token.

### Token service — Client Credentials

Lấy client secret của `delivery-service` từ Keycloak Admin Console → realm `nitrogen` → Clients → Credentials. Đọc secret vào biến shell, yêu cầu scope `accounts:read`:

```bash
read -s CLIENT_SECRET; echo
SERVICE_TOKEN="$(
  curl -fsS -X POST \
    http://localhost:8180/realms/nitrogen/protocol/openid-connect/token \
    -d grant_type=client_credentials \
    -d client_id=delivery-service \
    -d scope=accounts:read \
    --data-urlencode "client_secret=$CLIENT_SECRET" |
    jq -r '.access_token'
)"
```

Dùng token để đọc trang trạng thái tài khoản đầu tiên từ learner:

```bash
curl -fsS -H "Authorization: Bearer $SERVICE_TOKEN" \
  'http://localhost:8081/internal/v1/accounts?limit=1'
unset CLIENT_SECRET SERVICE_TOKEN
```

Learner kiểm tra `aud=nitrogen-learner-internal`, `azp=delivery-service`, `nitrogen_principal_type=service` và scope `accounts:read`. Phản hồi thành công có `items` và `nextCursor`. Xem `contracts/openapi/learner-internal-api.yaml`.

### Client cho Keycloak Admin API {#keycloak-admin-client}

Learner gọi Keycloak Admin API khi đọc role hiệu lực, ghi lệnh quản trị và chạy job đồng bộ trạng thái. Confidential client `learner-service` có service-account roles `view-users` và `manage-users` từ `realm-management`. Credential này riêng với ba client truy cập Learner internal API.

| Biến của process learner | Giá trị trong profile local |
|---|---|
| `NITROGEN_KEYCLOAK_ADMIN_REALM_URL` | Host mặc định `http://localhost:8180/admin/realms/nitrogen`. Nếu chạy trong mạng Compose, endpoint tương ứng là `http://keycloak:8080/admin/realms/nitrogen`. |
| `NITROGEN_KEYCLOAK_ADMIN_TOKEN_URI` | Host mặc định `http://localhost:8180/realms/nitrogen/protocol/openid-connect/token`. Process trong Docker cần dùng URL nội bộ có host `keycloak:8080`. |
| `NITROGEN_KEYCLOAK_ADMIN_CLIENT_SECRET` | Secret của `learner-service`. Local có fallback `NITROGEN_LEARNER_SERVICE_CLIENT_SECRET`. |

Lấy secret của `learner-service` từ **Clients → Credentials** rồi đặt `NITROGEN_LEARNER_SERVICE_CLIENT_SECRET` trong `.env.local`. Compose truyền secret này thành `NITROGEN_KEYCLOAK_ADMIN_CLIENT_SECRET` và cấu hình hai URL trong mạng Docker ở learner container. Khi chạy learner với `web,local` trên host, Spring dùng hai URL host mặc định và đọc cùng secret qua fallback. Sau khi thay đổi, khởi động lại tiến trình host hoặc chạy lại `docker compose --env-file .env.local -f compose.local.yml up -d learner` để áp dụng vào container. Khi thiếu credential, các operation cần đọc role hiện thời có thể trả `503 SERVICE_UNAVAILABLE`.

Với realm đã tồn tại, `scripts/keycloak-apply.py` có chế độ đọc và báo khác biệt mặc định, chỉ ghi khi truyền `--apply`. Script đọc `KEYCLOAK_ADMIN_USERNAME` và `KEYCLOAK_ADMIN_PASSWORD` cho phiên quản trị realm. Credential bootstrap đó tách khỏi secret runtime của learner. Script không đụng tới user, client secret hay SMTP. Sau khi áp dụng, tài khoản `TEACHER` và `ADMIN` phải thiết lập OTP ở lần đăng nhập kế tiếp.

### Xử lý lỗi xác thực

| HTTP / triệu chứng | Hướng kiểm tra |
|---|---|
| `401 UNAUTHENTICATED` sau khi token hết hạn | Lấy access token mới |
| `401 invalid_token` | Chữ ký, issuer, audience, `typ`, `azp`, thời gian token |
| `403 ACCESS_DENIED` | Principal đã xác thực nhưng thiếu role, scope hoặc ownership |
| `503` | Không thể tra trạng thái người dùng từ nguồn tin cậy; kiểm tra AccountResolver |
| `404` | Sai URL; xem Swagger hoặc `/v3/api-docs` |
| Claim/scope không như mong đợi | Kiểm tra mapper và client scopes trong realm |

Không ghi access token hoặc client secret vào issue, log và tài liệu công khai. Xem thêm [Authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).
