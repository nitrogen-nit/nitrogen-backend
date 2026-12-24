---
permalink: /admin/observability.html
layout: default
title: "Observability"
lang: vi
ref: admin/observability
---

# Observability

Nitrogen có một nền tảng observability tối thiểu cho local, dev dùng chung và
production. Ứng dụng chịu trách nhiệm về hợp đồng log, metric, trace và health.
Stack observability local nằm ở repository hạ tầng, trang
`nitrogen-infrastructure/documentation/docs/admin/observability.md`.

Mỗi service báo `spring.application.name` của chính nó (learner, authoring, delivery hoặc notification). Truy vấn health và metric trên cổng của service đó; một instance learner khoẻ không có nghĩa là delivery đã sẵn sàng.

## Hợp đồng trường log

Profile local giữ log console dễ đọc, có correlation ID ở cột level
(`INFO [cid:<id>]`). Profile `dev` và `prod` ghi log JSON có cấu trúc (định dạng
`logstash`) bằng structured logging của Spring Boot; các trường bổ sung đến từ
`NitrogenStructuredLoggingJsonMembersCustomizer`.

Mọi log có cấu trúc phải có:

| Trường | Nguồn |
|---|---|
| `timestamp` | Thời điểm của sự kiện log |
| `level` | Mức log |
| `logger` | Tên logger |
| `message` | Nội dung log |
| `service` | `spring.application.name` |
| `environment` | `NITROGEN_ENVIRONMENT` |
| `applicationVersion` | `NITROGEN_APPLICATION_VERSION` |
| `correlationId` | `X-Correlation-ID` hoặc UUID tự sinh |
| `traceId` | Giá trị MDC của Micrometer/OpenTelemetry khi bật tracing |
| `spanId` | Giá trị MDC của Micrometer/OpenTelemetry khi bật tracing |

Không log password, header Authorization, cookie, token, URL database có kèm
credential, hay body request/response có thể chứa dữ liệu nhạy cảm.

## Correlation ID

Quy ước HTTP:

```text
Request header: X-Correlation-ID
Response header: X-Correlation-ID
MDC key: correlationId
```

Filter chỉ dùng lại correlation ID của client khi giá trị dài tối đa 128 ký tự
và khớp `[A-Za-z0-9][A-Za-z0-9._:-]*`. Giá trị thiếu hoặc không hợp lệ được thay
bằng UUID tự sinh. Giá trị MDC được xoá trong `finally`.

`CorrelationIdFilter` đăng ký sớm với `@Order(Ordered.HIGHEST_PRECEDENCE + 10)` và ghi một dòng log cho
mỗi request: `HTTP request completed method=... path=... status=... durationMs=...`.

Audit log và security event lưu cùng correlation ID, nên có thể lần một request
từ log tới `administration.audit_logs` và `administration.security_events`.

Khi truyền qua RabbitMQ, dùng trường `MessageEnvelope.correlationId` có sẵn.
`CorrelationId.currentUuidOrNew()` dành cho producer cần correlation dạng UUID
lấy từ ngữ cảnh HTTP request hiện tại. Nếu header hợp lệ theo regex nhưng không
phải UUID, audit/HTTP log có thể giữ chuỗi gốc trong khi outbox hoặc HTTP lookup
nội bộ sinh UUID mới. `LearnerAccountClient.lookup` truyền header correlation.
`page` không thiết lập header này tường minh. Consumer lưu correlation UUID vào
`processed_messages`. Có thể tra trạng thái replica theo service, queue và
`source_version` khi cần đối soát một lần cập nhật.

## Metric

Prometheus được mở tại:

```text
/actuator/prometheus
```

Các endpoint actuator được mở:

| Profile | Endpoint |
|---|---|
| mặc định, `local`, `dev` | `health`, `info`, `metrics`, `prometheus`, `modulith` |
| `prod` | `health`, `info`, `prometheus` |

Security cho phép `GET` ẩn danh vào `/actuator/health/**`, `/actuator/info` và
`/actuator/prometheus`; các endpoint actuator khác cần xác thực.

Tag chung gắn vào mọi meter:

```text
application=<learner|authoring|delivery|notification>
environment=<local|dev|prod>
version=<artifact version or git sha>
```

Không thêm tag có nhiều giá trị khác nhau (high cardinality) như user ID,
correlation ID, URL động, nội dung exception hay giá trị trong payload request.

Metric nền gồm JVM, HTTP server, HikariCP, process/system, thời gian khởi động
ứng dụng và RabbitMQ khi instrumentation của Spring cung cấp cho runtime đang chạy.

Metric được xuất bằng cách Prometheus scrape. Đẩy metric qua OTLP bị tắt trong
nền tảng này, để có thể bật tracing mà không cần receiver metric OTLP.

## Tracing

Tracing dùng Micrometer Tracing với OpenTelemetry/OTLP. Biến runtime:

| Biến | Mặc định local | Mặc định dev | Mặc định prod |
|---|---|---|---|
| `NITROGEN_TRACING_ENABLED` | `false` | `true` | `true` |
| `NITROGEN_TRACING_SAMPLING_PROBABILITY` | `0.0` | `1.0` | `0.1` |
| `NITROGEN_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | đặt theo collector | đặt theo collector |

`nitrogen-defaults.yml` dùng giá trị dự phòng `http://localhost:4318/v1/traces`
ở mọi profile, nên dev và prod phải đặt `NITROGEN_OTLP_ENDPOINT` rõ ràng khi bật
tracing. Thiếu collector không làm ứng dụng dừng.

Resource OpenTelemetry mang `service.name`, `service.version` và
`deployment.environment.name`. Xuất metric qua OTLP bị tắt.

## Health group

Endpoint:

```text
/actuator/health
/actuator/health/liveness
/actuator/health/readiness
```

Liveness chỉ gồm `livenessState`. Readiness gồm `readinessState` và PostgreSQL
(`db`). Health của RabbitMQ mặc định tắt với `web`, vì request web vẫn xử lý được
và việc gửi event bền vững đã có outbox bảo vệ. `local` bật lại
(`NITROGEN_RABBIT_HEALTH_ENABLED` mặc định `true` ở đó), và profile `worker` luôn bật.

Chi tiết health mặc định là `when-authorized`, kể cả ở `dev`; `prod` đặt thành `never`.

## Lệnh local

```bash
./scripts/local-up.sh
./scripts/local-smoke.sh
./scripts/local-down.sh
```

Để thử tracing trong Docker local với collector của repository hạ tầng:

```bash
NITROGEN_TRACING_ENABLED=true \
NITROGEN_TRACING_SAMPLING_PROBABILITY=1.0 \
NITROGEN_DOCKER_OTLP_ENDPOINT=http://host.docker.internal:4318/v1/traces \
./scripts/local-up.sh
```

Khi chạy trong IntelliJ, dùng `SPRING_PROFILES_ACTIVE=web,local` và
`NITROGEN_OTLP_ENDPOINT=http://localhost:4318/v1/traces` nếu bật tracing. Ứng
dụng ghi log URL backend local sau khi embedded web server khởi động.

## CI

Trong `.github/workflows/ci.yml`, job `libs` chạy `verify` cho thư viện bị ảnh hưởng,
bao gồm `CorrelationIdFilterTest`, `MessageEnvelopeTest` và
`ObservabilityEndpointIntegrationTest` khi platform được verify. Matrix `service`
chạy `verify` và bước test observability theo module service. Bước này cho phép
bỏ qua tên test không có trong module đang chọn.

### Đối soát request và event

| Điểm quan sát | Nguồn và cách đọc |
|---|---|
| HTTP request | `CorrelationIdFilter`, `SecurityExceptionHandler` và `GlobalExceptionHandler`. Ghép HTTP status, errorCode, correlation ID và log method/path. |
| Metric theo service | `ObservabilityConfig.commonTags` gắn application, environment, version. Scrape `/actuator/prometheus` từ cổng process tương ứng. |
| Trace | `nitrogen-defaults.yml` cấu hình trace exporter và sampling. Tìm `traceId`/`spanId` trong log khi context tracing được cấp. |
| Publish / consume | Đối chiếu `outbox_events` theo status, retry, timestamp và lỗi cuối; `processed_messages` theo consumer/message ID; RabbitMQ theo main/retry/DLQ. |
| Độ mới account | Đọc `replica.known_users.verified_at` và log `Cannot verify account state with learner`. Readiness có thể vẫn UP khi lookup cần learner hoặc Keycloak bị lỗi. |

Các nguồn này hỗ trợ chẩn đoán hiện tại. SLO end-to-end cho khóa tài khoản và alert theo lag chưa có bằng chứng được thiết lập trong repo backend.

## Xử lý sự cố

Nếu thiếu `/actuator/prometheus`, kiểm tra `micrometer-registry-prometheus` có
trên classpath và `management.endpoints.web.exposure.include` có `prometheus`.

Nếu readiness là `DOWN`, kiểm tra kết nối PostgreSQL trước. RabbitMQ không nằm
trong readiness group, nhưng khi bật health của Rabbit (`local`, `worker` hoặc
`NITROGEN_RABBIT_HEALTH_ENABLED=true`), broker ngừng hoạt động sẽ làm
`/actuator/health` tổng thành `DOWN`.

Nếu không thấy trace, kiểm tra `NITROGEN_TRACING_ENABLED=true`, tỉ lệ lấy mẫu
lớn hơn `0.0`, và endpoint OTLP trỏ tới collector mà tiến trình chạy ứng dụng
truy cập được.
