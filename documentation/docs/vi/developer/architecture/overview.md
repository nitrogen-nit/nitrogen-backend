---
permalink: /developer/architecture/overview.html
layout: default
title: "Thiết kế hệ thống"
last_reviewed: 2026-12-25
lang: vi
ref: developer/architecture/overview
---

# Thiết kế hệ thống

Nitrogen chạy bốn ứng dụng Spring Boot trong một Maven reactor. Mỗi ứng dụng có database riêng. Spring Modulith và ArchUnit kiểm soát ranh giới package bên trong từng ứng dụng. Các service giao tiếp qua HTTP và RabbitMQ.

## System context

```mermaid
flowchart LR
    U["Người học / người dạy"] --> W["Web client"]
    W -->|"Authorization Code + PKCE"| K["Keycloak · OIDC Provider"]
    K -->|"Access token"| W
    W -->|"HTTP API · Bearer JWT"| N["Nitrogen Backend"]
    N -->|"Đọc JWKS khi cần"| K
    O["Vận hành"] -->|"Actuator / Prometheus"| N
    N -.->|"OTLP nếu được cấu hình"| T["Trace collector"]
```

Client dùng `nitrogen-web` để đăng nhập và gọi learner tạo hồ sơ trước khi vào chức năng cần danh tính nghiệp vụ. Gateway là ranh giới triển khai được ADR yêu cầu bảo vệ `/internal/**`. Compose hiện công bố trực tiếp các web port trên loopback. Xem [xác thực và phân quyền]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).

## Backend container

```mermaid
flowchart TB
    H["Host · 127.0.0.1"]
    subgraph C["Docker Compose · nitrogen-local"]
        K["Keycloak · 8180 → 8080"]
        L["Learner web · 8081"]
        A["Authoring web · 8082"]
        D["Delivery web · 8083"]
        N["Notification web · 8084"]
        WK["Authoring / Delivery / Notification worker"]
        DB["PostgreSQL · 5432"]
        MQ["RabbitMQ · 5672 / 15672"]
    end
    H --> K & L & A & D & N
    L & A & D & N & WK & K --> DB
    L & A & D & N & WK --> MQ
```

`web` bật controller và scheduler. `worker` bật listener với Actuator riêng trên `9082`–`9084` trong mạng Compose. `web` và `worker` cùng kéo theo `core` và dùng một image theo service. `scripts/local-up.sh` khởi động bốn web process và ba replica worker. Keycloak có bước khởi động riêng. Nguồn cấu hình nằm ở `compose.local.yml`, `Dockerfile`, `services/*/src/main/resources/application.yml` và `libs/nitrogen-platform/src/main/resources/nitrogen-defaults.yml`. Xem [setup local]({{ '/developer/setup.html' | relative_url }}).

## Bounded context và trạng thái

**Implemented** nghĩa là có đường chạy trong implementation. **Partially Implemented** nghĩa là đã có một phần schema, code hoặc contract. **Planned** chỉ mô tả phạm vi còn thiếu, không ấn định lịch triển khai.

| Service | Ranh giới và trạng thái |
|---|---|
| Learner | **Implemented** với danh tính, hồ sơ, đăng ký và xác minh email qua API riêng, audit/security event và API trạng thái account. **Partially Implemented** với quản trị user. Runtime đã có search/get, lock/unlock, grant/revoke, account event và job đồng bộ Keycloak. OpenAPI công khai còn thiếu sáu operation admin. **Planned** với nghiệp vụ progress và flashcard, hiện có schema. |
| Authoring | **Partially Implemented** với curriculum. Có entity và thao tác thêm/di chuyển node ở application service. **Planned** với REST curriculum, chemistry, content, assessment, examination và simulation. Các module này có schema hoặc ranh giới package. |
| Delivery | **Implemented** với tạo, liệt kê và đọc lượt luyện tập theo chủ sở hữu. **Partially Implemented** với practice runtime nói chung vì schema đã có item, response và grading. **Planned** với nhận câu trả lời, submit, chấm, kết quả và phát dữ liệu progress. |
| Notification | **Implemented** với worker đồng bộ account. **Planned** với consumer gửi email và theo dõi kết quả gửi. `email` hiện có schema và package boundary. |

Đọc [thiết kế module và database]({{ '/developer/architecture/module-ownership.html' | relative_url }}), [Identity]({{ '/developer/services/identity.html' | relative_url }}) và [Practice]({{ '/developer/services/practice.html' | relative_url }}).

## Giao tiếp giữa các service

```mermaid
flowchart LR
    L["learner web · account gốc"] -->|"learner-service · Admin API"| K
    L -->|"OutboxPublisher sau commit"| X["RabbitMQ · nitrogen.events.v1"]
    X -->|"core.user.*"| A["authoring-worker"]
    X -->|"core.user.*"| D["delivery-worker"]
    X -->|"core.user.*"| N["notification-worker"]
    A --> AR[("authoring_db · replica")]
    D --> DR[("delivery_db · replica")]
    N --> NR[("notification_db · replica")]
    AW["authoring web"] -->|"lookup / backfill"| L
    DW["delivery web"] -->|"lookup / backfill"| L
    NW["notification web"] -->|"lookup / backfill"| L
    AW --> AR
    DW --> DR
    NW --> NR
    AW & DW & NW -->|"Client Credentials"| K["Keycloak"]
```

| Bên gọi | Learner | Authoring | Delivery | Notification | Keycloak | RabbitMQ |
|---|---|---|---|---|---|---|
| Web client | Đăng ký, xác minh, hồ sơ | | Practice | | OIDC | |
| Learner | Database gốc | | | | JWKS và Admin API | Publish outbox |
| Authoring | Account lookup và backfill | Database riêng | | | JWKS và service token | Nhận account event |
| Delivery | Account lookup và backfill | | Database riêng | | JWKS và service token | Nhận account event |
| Notification | Account lookup và backfill | | | Database riêng | JWKS và service token | Nhận account event |

Các ô trống biểu thị không có tích hợp runtime trong checkout đã rà soát. Các process web đều có hạ tầng publisher dùng chung. Producer nghiệp vụ quan sát được hiện nằm ở learner. Giao tiếp đọc trạng thái qua `LearnerAccountClient` chỉ dùng HTTP API của learner. Các worker ghi vào database đích của chính mình. Xem [event và account projection]({{ '/developer/architecture/messaging.html' | relative_url }}).

## Shared library dependency

```mermaid
flowchart LR
    L["learner"] --> P["nitrogen-platform"]
    S["authoring / delivery / notification"] --> P
    S --> R["nitrogen-account-replica"]
    R --> P
    P --> C["nitrogen-common"]
    L -.->|"test"| T["nitrogen-test-support"]
    S -.->|"test"| T
    P -.->|"test"| T
    R -.->|"test"| T
    T --> C
```

| Thư viện | Trách nhiệm |
|---|---|
| `nitrogen-common` | Base entity, UUIDv7, JSONB converter, `@ModuleReference`, `BusinessException`, `ErrorCode`, `GlobalExceptionHandler`. |
| `nitrogen-platform` | Security, `ServiceTokenInterceptor`, Spring configuration, Flyway integration, JPA auditing, OpenAPI, job scheduler, outbox, dedup, AMQP, log và metrics. |
| `nitrogen-account-replica` | Account resolver, HTTP client, consumer và backfill, kèm schema `replica`. Ba service nhúng cùng thư viện và giữ dữ liệu độc lập. |
| `nitrogen-test-support` | Testcontainers, test profile, fixture token, kiểm tra endpoint authorization, module, schema và database role. |

Mũi tên mô tả dependency khai báo trong các `pom.xml`. Thư viện test có scope `test` ở service. Không có Maven dependency trực tiếp giữa bốn service.

## Database ownership

```mermaid
flowchart LR
    L["learner"] --> LD[("learner_db")]
    A["authoring"] --> AD[("authoring_db")]
    D["delivery"] --> DD[("delivery_db")]
    N["notification"] --> ND[("notification_db")]
    K["Keycloak"] --> KD[("keycloak_db")]
    DD -.->|"practice.user_id · UUID logic"| LD
    DD -.->|"origin / topic · UUID logic"| AD
    AD & DD & ND -.->|"replica.user_id · UUID logic"| LD
```

Đường liền biểu thị kết nối database của chủ sở hữu, đường đứt biểu thị tham chiếu logic. Local dùng một PostgreSQL instance chứa nhiều database. PostgreSQL init tạo role app/owner theo database. Xem [ER diagram và constraint]({{ '/developer/architecture/module-ownership.html' | relative_url }}).

## Package dependency

```mermaid
flowchart LR
    W["module.web"] --> S["module.service"]
    W --> DTO["module.dto"]
    S --> R["module.repository"]
    S --> D["module.domain"]
    S --> DTO
    R --> D
    S -->|"facade cùng service"| API["module khác · api / dto / events"]
    S --> I["integration.api / dto"]
    W & S --> P["platform · security / kỹ thuật"]
    D --> C["common · shared kernel"]
```

Mỗi application bắt đầu dưới `vn.nitrogen`. Package `web` nhận HTTP và trả DTO, `service` điều phối nghiệp vụ và transaction, `repository` đọc/ghi dữ liệu, `domain` giữ entity và quy tắc domain. Mapper hiện chủ yếu là method trong service/facade. Ranh giới được khai báo trong `package-info.java` và kiểm bằng `ModularityTest`, `GlobalArchitectureTest` và các test kiến trúc module. Dependency ra `integration` cần được khai báo theo module thực tế. Xem [request lifecycle]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}#http-request-lifecycle).

## Platform components

| Thành phần | Vai trò và bằng chứng |
|---|---|
| Java 21, Spring Boot 4.1.1, Spring MVC | `pom.xml` và các lớp `*Application`. Profile web dùng servlet và REST. |
| Spring Security, Keycloak | OAuth2 Resource Server, JWT và method security. Realm local ở `infra/keycloak/realms/nitrogen-realm.json`. |
| PostgreSQL, Flyway | Schema per module và history per database. `local` và `dev` bật Flyway. `prod` tách migration khỏi startup. |
| RabbitMQ, Transactional Outbox | `OutboxService`, `OutboxPublisher`, `RabbitTopologyConfig`, `UserEventListener` và dedup tại database consumer. |
| Actuator, Micrometer, Prometheus, OpenTelemetry | Health, metrics, trace export tùy profile. Xem [observability]({{ '/admin/observability.html' | relative_url }}). |
| Testcontainers, Spring Modulith, ArchUnit | Test PostgreSQL, RabbitMQ, Keycloak và ranh giới package/schema. Xem [kiểm thử]({{ '/developer/testing-and-release.html' | relative_url }}). |
| Redis | Rà từ dependencies, cấu hình và Compose cho thấy account projection dùng PostgreSQL. JWKS được cache trong resource server. |

## Architecture review

Đánh giá dưới đây dựa trên source và contract trong working tree. Mức **P1** dùng cho correctness hoặc ranh giới bảo mật cần xác nhận trước khi triển khai. **P2** dùng cho khả năng phục hồi, vận hành hoặc độ chính xác contract. **P3** dùng cho bảo trì.

| Ưu tiên | Source và phát hiện | Ảnh hưởng | Đề xuất |
|---|---|---|---|
| P1 | `PracticeAttemptService.start` bắt lỗi `saveAndFlush` rồi query lại trong cùng transaction. Constraint violation tại PostgreSQL có thể làm transaction không còn dùng được. | Request tạo đồng thời có thể trả 500 thay vì replay kết quả hoặc 409. | Bổ sung integration test đồng thời trên PostgreSQL. Đọc lại sau rollback hoặc dùng thao tác insert hiểu conflict. |
| P1 | `SecurityConfig` bảo vệ `/internal/**` bằng token/scope ở controller. Cấu hình công bố route từ gateway nằm ngoài repo. | Khó kiểm chứng giả định internal network từ Compose. | Xác minh route chỉ được công bố trên mạng nội bộ ở môi trường triển khai và kiểm tra theo token matrix. |
| P2 | `OutboxPublisher` claim batch rồi gửi từng message với confirm timeout. Mỗi lease và timeout được đặt độc lập. | Khi broker chậm, batch lớn có thể dùng hết lease trước khi xử lý dòng cuối, làm tăng giao lại. | Đo độ trễ theo batch và số lease hết hạn. Điều chỉnh batch/lease theo kết quả hoặc làm mới lease khi cần. |
| P2 | `UserEventListener.deadLetter` gọi `RabbitTemplate.send` rồi ACK bản gốc. Hàm này không đợi publisher confirm như `OutboxPublisher`. | Khó xác nhận broker đã giữ bản DLQ khi kết nối lỗi sát thời điểm ACK. | Kiểm thử lỗi broker và chờ confirm trước ACK nếu vận hành yêu cầu chắc chắn lưu DLQ. |
| P2 | `KnownUserBackfill.run` quét toàn bộ account theo page, mỗi instance web có scheduler riêng. `KnownUserAccountResolver` lookup đồng bộ ở miss/stale. | Nhiều replica hoặc user hết hạn cùng lúc có thể dồn tải vào learner và Keycloak. | Đo lookup, backlog và backfill theo service. Xem xét điều phối một lịch backfill mỗi deployment và giảm lookup trùng sau khi có số liệu. |
| P2 | `UserRegistrationService` phát hai event đăng ký. `ReplicaTopologyConfig` chỉ bind `core.user.*` theo hai key cụ thể. | Native registration trả 202 nhưng mail chưa có đường gửi từ backend; outbox publish có thể bị return. | Giữ rõ giới hạn tích hợp, thêm notification consumer và hợp đồng mail khi thực hiện tính năng. |
| P2 | ADR 0004 mô tả service tránh phụ thuộc learner khi xác minh người gọi. `KnownUserAccountResolver` hiện có lookup có điều kiện. Kế hoạch NIT-162 nêu 30 giây và mục tiêu lan truyền 5 giây, còn cấu hình mặc định là 4 phút, giới hạn 5 phút. | Dễ hiểu sai cửa sổ khóa và giả định fault isolation. | Thống nhất SLA thực tế và đo từ commit đến khi cả ba service từ chối. |
| P3 | Comment ở `PracticeAttemptService.start` và phần mô tả request trong OpenAPI dùng cụm token subject thay cho UUID đã resolve. | Developer có thể coi `sub` là `identity.users.id`. | Cập nhật comment và contract trong PR phù hợp. Xem [đối chiếu API]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}#api-contract-audit). |

Ranh giới dữ liệu và cohesive service layer giúp test domain độc lập với network. Hai điểm ghép kết trực tiếp là HTTP fallback tới learner và runtime chung qua thư viện platform. Transaction cục bộ với outbox giảm rủi ro ghi DB và publish lệch nhau, trong khi consistency liên service phụ thuộc version, retry và độ mới replica. Partition database và `SKIP LOCKED` cho phép mở rộng độc lập, với chi phí theo dõi backlog và đọc lại trạng thái. Test support dùng chung giúp duy trì cùng quy tắc giữa bốn service.
