---
permalink: /developer/architecture/overview.html
layout: default
title: "Kiến trúc microservice"
last_reviewed: 2026-12-09
lang: vi
ref: developer/architecture/overview
---

# Kiến trúc microservice

## Cấu trúc hiện tại

| Service / Maven module | Database local | HTTP web / worker | Nghiệp vụ |
|---|---|---|---|
| services/learner | learner_db | 8081 / 9081 | identity, administration, progress, flashcard |
| services/authoring | authoring_db | 8082 / 9082 | curriculum, chemistry, content, assessment, examination, simulation |
| services/delivery | delivery_db | 8083 / 9083 | practice |
| services/notification | notification_db | 8084 / 9084 | email |

Các cổng và tên database đến từ application.yml của từng service. Compose hiện khởi động vai trò web; worker là vai trò riêng, không tự chạy khi web hoạt động.

```mermaid
flowchart LR
  Client[Web / mobile / Swagger] --> ID[learner :8081]
  Client --> AU[authoring :8082]
  Client --> PR[delivery :8083]
  ID --> IDDB[(learner_db)]
  AU --> AUDB[(authoring_db)]
  PR --> PRDB[(delivery_db)]
  NT[notification :8084] --> NTDB[(notification_db)]
  ID --- MQ[(RabbitMQ)]
  AU --- MQ
  PR --- MQ
  NT --- MQ
```

Đây là cấu trúc ứng dụng và hạ tầng được khai báo; broker kết nối không có nghĩa mọi event nghiệp vụ đã có producer/consumer. notification chỉ nhận event từ RabbitMQ, không nhận request từ client. Theo kế hoạch v3 còn thiếu Keycloak (NIT-175) và Nginx làm cửa vào (NIT-163); repo chưa khai báo các thành phần này.

## Thư viện dùng chung

- nitrogen-common: base entity, UUIDv7, error model và web exception handler.
- nitrogen-platform: security, messaging, observability, scheduling, module integration và nitrogen-defaults.yml.
- nitrogen-test-support: Testcontainers, test profile, ArchUnit/Flyway rules trong package nitrogen.testing.

Service không có Maven dependency vào service khác. Các facade api chỉ dùng trong cùng JVM; giao tiếp giữa service phải qua HTTP/event contract. Shared library chia sẻ mã kỹ thuật; không tạo một integration database chung.

## Database và migration

Mỗi service có database và flyway_history riêng; migration integration nằm trong thư viện platform và được nạp ở từng database. Local Compose hiện dùng chung PostgreSQL user cho mọi database: đây là tiện ích local, chưa phải cô lập quyền production. Production cần credential và quyền migration riêng.

Practice không còn FK tới identity.users và không gọi IdentityQueryApi. Contract hiện yêu cầu subject token là UUID userId. Cần chốt issuer, audience, trạng thái tài khoản và ownership trước khi dùng API với dữ liệu thật; xem [bảo mật hiện tại]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).

Xem [ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}), [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}), [messaging]({{ '/developer/architecture/messaging.html' | relative_url }}) và [setup]({{ '/developer/setup.html' | relative_url }}).
