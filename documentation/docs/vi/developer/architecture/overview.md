---
permalink: /developer/architecture/overview.html
layout: default
title: "Thiết kế hệ thống"
last_reviewed: 2026-12-15
lang: vi
ref: developer/architecture/overview
---

# Thiết kế hệ thống

Nitrogen gồm bốn service Spring Boot trong một Maven multi-module repository, mỗi service có database riêng, giao tiếp với nhau qua HTTP và event trên RabbitMQ. Keycloak đảm nhận đăng nhập.

## Yêu cầu kiến trúc

- **Dữ liệu tách theo service:** service chỉ đọc và ghi database của mình; dữ liệu của service khác đi qua API hoặc event.
- **Triển khai độc lập:** mỗi service một image, build và chạy riêng.
- **Bảo mật không phụ thuộc mạng nội bộ:** mọi service tự kiểm access token và phân quyền, kể cả khi request đã qua gateway.
- **Không mất event:** event được ghi cùng transaction nghiệp vụ và giao ít nhất một lần; consumer chịu được message trùng.
- **Vận hành gọn cho nhóm nhỏ:** chạy được trên một máy bằng Docker Compose, dùng chung code kỹ thuật qua thư viện.

## Thiết kế tổng thể

![Sơ đồ thành phần: client, Keycloak, bốn service, PostgreSQL và RabbitMQ]({{ '/docs/vi/developer/architecture/assets/system-components.svg' | relative_url }})

*Sơ đồ thành phần (UML component diagram)*

| Thành phần | Trách nhiệm | Giao tiếp |
|---|---|---|
| `learner` (:8081) | Tài khoản, audit và security event, tiến độ, flashcard | REST, event |
| `authoring` (:8082) | Chương trình, dữ liệu hoá học, nội dung, ngân hàng câu hỏi, đề thi, mô phỏng | REST, event |
| `delivery` (:8083) | Lượt làm bài, câu trả lời, chấm điểm | REST, event |
| `notification` (:8084) | Gửi email theo event; không nhận request từ client | Event |
| Keycloak | Đăng nhập, MFA, phát access token | OIDC, JWKS |
| PostgreSQL | Một database cho mỗi service và cho Keycloak | JDBC |
| RabbitMQ | Chuyển event giữa service | AMQP |

### Lý do

| Quyết định | Vì sao | Đánh đổi |
|---|---|---|
| Mỗi service một database | Không service nào phụ thuộc schema của service khác | Không có khoá ngoại xuyên service; nhất quán theo kiểu eventual |
| Event qua transactional outbox | Event không mất khi broker lỗi, không phát event của transaction đã rollback | Event đến trễ vài giây; consumer phải idempotent |
| Kiểm JWT cục bộ bằng JWKS | Không gọi Keycloak ở mỗi request | Quyền trong token có thể cũ tới khi token hết hạn |
| `AccountResolver` ánh xạ `(iss, sub)` sang `users.id` | Giữ UUID nghiệp vụ độc lập với Keycloak, chặn được tài khoản bị khoá | Thêm một lần tra cứu cho mỗi request của người dùng |
| Thư viện `nitrogen-platform` dùng chung | Security, outbox, observability giống nhau ở mọi service | Đổi thư viện phải build lại mọi service |

Chi tiết quyết định ở [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}).

## Triển khai

![Sơ đồ triển khai local bằng Docker Compose]({{ '/docs/vi/developer/architecture/assets/deployment-local.svg' | relative_url }})

*Triển khai local (UML deployment diagram)*

- `compose.local.yml` chạy các container trong network `nitrogen-local`; cổng chỉ mở trên `127.0.0.1`.
- Image của service build từ một `Dockerfile` với `--build-arg SERVICE=<service>`, đẩy lên `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`. CI build JAR một lần ngoài Docker rồi dùng `--target prebuilt` để chép đúng JAR đó vào image; build mặc định (local, Compose) tự build JAR trong Docker.
- Mỗi service có hai vai trò: `web` (HTTP, outbox publisher) và `worker` (listener RabbitMQ). Compose chạy vai trò `web`.
- Lệnh chạy và cấu hình ở [setup]({{ '/developer/setup.html' | relative_url }}).

## Mô hình dữ liệu

![Mô hình dữ liệu: mỗi service một database]({{ '/docs/vi/developer/architecture/assets/data-model.svg' | relative_url }})

*Database và schema theo service (nét đứt: tham chiếu logic bằng UUID)*

- Mỗi module sở hữu một schema; migration của service chỉ tạo schema của module thuộc service đó.
- Schema `integration` (`outbox_events`, `processed_messages`) có trong mọi database, do thư viện platform tạo.
- Tham chiếu sang service khác là cột UUID không có khoá ngoại, ví dụ `practice_attempts.user_id`.

Danh sách bảng theo module ở [module ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }}).

## Kiến trúc bên trong service

![Các tầng bên trong một service và thư viện nitrogen-platform]({{ '/docs/vi/developer/architecture/assets/service-layers.svg' | relative_url }})

*Các tầng của một service (UML component diagram)*

- `web`: controller, DTO, annotation quyền. Không chứa logic nghiệp vụ.
- `service`: transaction, kiểm quyền trên bản ghi (`AccessPolicy`), ghi outbox.
- `repository` + `domain`: Spring Data JPA và entity.
- Module trong cùng service gọi nhau qua facade `api`; Spring Modulith kiểm ranh giới module.

## Luồng event

![Luồng event từ outbox tới consumer]({{ '/docs/vi/developer/architecture/assets/event-flow.svg' | relative_url }})

*Đường đi của một event*

Service ghi event vào `outbox_events` trong cùng transaction nghiệp vụ. `OutboxPublisher` đọc outbox và publish vào `nitrogen.events.v1`; consumer dùng `processed_messages` để bỏ qua message trùng. Message bị reject đi vào dead-letter. Chi tiết ở [messaging]({{ '/developer/architecture/messaging.html' | relative_url }}).

## Các luồng khác

- Request có token và service gọi service: [authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).
- Đăng ký và xác minh email: [Identity]({{ '/developer/services/identity.html' | relative_url }}).
- Mở lượt làm bài: [Practice]({{ '/developer/services/practice.html' | relative_url }}).
