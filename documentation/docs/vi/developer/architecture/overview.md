---
permalink: /developer/architecture/overview.html
layout: default
title: "Kiến trúc bốn service"
last_reviewed: 2026-12-09
lang: vi
ref: developer/architecture/overview
---

# Kiến trúc bốn service

## Cấu trúc hiện tại

| Service / Maven module | Database local | HTTP web / worker | Nghiệp vụ |
|---|---|---|---|
| services/identity-service | nitrogen_identity | 8081 / 9081 | identity, administration |
| services/authoring-service | nitrogen_authoring | 8082 / 9082 | curriculum, chemistry, content, assessment, examination, simulation |
| services/practice-service | nitrogen_practice | 8083 / 9083 | practice |
| services/learning-service | nitrogen_learning | 8084 / 9084 | progress, flashcard |

Các cổng và tên database đến từ application.yml của từng service. Compose hiện khởi động vai trò web; worker là vai trò riêng, không tự chạy khi web hoạt động.

```mermaid
flowchart LR
  Client[Web / mobile / Swagger] --> ID[identity-service :8081]
  Client --> AU[authoring-service :8082]
  Client --> PR[practice-service :8083]
  Client --> LE[learning-service :8084]
  ID --> IDDB[(nitrogen_identity)]
  AU --> AUDB[(nitrogen_authoring)]
  PR --> PRDB[(nitrogen_practice)]
  LE --> LEDB[(nitrogen_learning)]
  ID --- MQ[(RabbitMQ)]
  AU --- MQ
  PR --- MQ
  LE --- MQ
```

Đây là cấu trúc ứng dụng và hạ tầng được khai báo; broker kết nối không có nghĩa mọi event nghiệp vụ đã có producer/consumer. Repo hiện không khai báo gateway, Keycloak hoặc notification-service.

## Thư viện dùng chung

- nitrogen-common: base entity, UUIDv7, error model và web exception handler.
- nitrogen-platform: security, messaging, observability, scheduling, module integration và nitrogen-defaults.yml.
- nitrogen-test-support: Testcontainers, test profile, ArchUnit/Flyway rules trong package nitrogen.testing.

Service không có Maven dependency vào service khác. Các facade api chỉ dùng trong cùng JVM; giao tiếp giữa service phải qua HTTP/event contract. Shared library chia sẻ mã kỹ thuật; không tạo một integration database chung.

## Database và migration

Mỗi service có database và flyway_history riêng; migration integration nằm trong thư viện platform và được nạp ở từng database. Local Compose hiện dùng chung PostgreSQL user cho bốn database: đây là tiện ích local, chưa phải cô lập quyền production. Production cần credential và quyền migration riêng.

Practice không còn FK tới identity.users và không gọi IdentityQueryApi. Contract hiện yêu cầu subject token là UUID userId. Cần chốt issuer, audience, trạng thái tài khoản và ownership trước khi dùng API với dữ liệu thật; xem [bảo mật hiện tại]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).

Xem [ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}), [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}), [messaging]({{ '/developer/architecture/messaging.html' | relative_url }}) và [setup]({{ '/developer/setup.html' | relative_url }}).
