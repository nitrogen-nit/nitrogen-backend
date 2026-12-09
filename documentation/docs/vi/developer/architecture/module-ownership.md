---
permalink: /developer/architecture/module-ownership.html
layout: default
title: "Quyền sở hữu service và module"
lang: vi
ref: developer/architecture/module-ownership
---

# Quyền sở hữu service và module

Nitrogen gồm các service learner, authoring, delivery và notification ([ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }})). Mỗi service có database PostgreSQL riêng và chứa một hoặc nhiều module nghiệp vụ. Bên trong một service, mỗi module nghiệp vụ sở hữu một schema cùng các bảng, repository, service và REST endpoint của nó. Module khác chỉ được gọi `api`, `dto` và `events` (nếu có).

## Service, module và schema

| Service | Database (local) | Module | Schema | Bảng hiện có |
|---|---|---|---|---|
| `learner` | `learner_db` | `identity` | `identity` | `users`, `user_roles`, `oauth_accounts`, `refresh_tokens`, `password_reset_tokens`, `email_verification_tokens` |
| | | `administration` | `administration` | `audit_logs`, `security_events` |
| | | `progress` | `progress` | Mới giữ chỗ schema, chưa có bảng |
| | | `flashcard` | `flashcard` | Mới giữ chỗ schema, chưa có bảng |
| `authoring` | `authoring_db` | `curriculum` | `curriculum` | Mới giữ chỗ schema, chưa có bảng |
| | | `chemistry` | `chemistry` | Mới giữ chỗ schema, chưa có bảng |
| | | `content` | `content` | Mới giữ chỗ schema, chưa có bảng |
| | | `assessment` | `assessment` | Mới giữ chỗ schema, chưa có bảng |
| | | `examination` | `examination` | Mới giữ chỗ schema, chưa có bảng |
| | | `simulation` | `simulation` | Mới giữ chỗ schema, chưa có bảng |
| `delivery` | `delivery_db` | `practice` | `practice` | `practice_attempts`, `attempt_items`, `exercise_responses`, `grading_runs`, `attempt_topic_results` |
| `notification` | `notification_db` | `email` | `email` | Mới giữ chỗ schema, chưa có bảng |
| mọi service | database của chính nó | `integration` | `integration` | `outbox_events`, `processed_messages` (mỗi database một bộ) |

Ánh xạ này nằm trong `NitrogenModules.SERVICE_MODULES` (`libs/nitrogen-test-support`).

## Đóng gói bên trong service

Mỗi module sở hữu các package domain, repository, service và web của mình. Chỉ `api`, `dto` và `events` (nếu có) công khai cho module khác. Khai báo phụ thuộc trong `package-info.java` và kiểm tra bằng `ApplicationModules`/ArchUnit. Module kỹ thuật `common` và `platform` vẫn mở, nhưng không mở database của service khác. Đây là các quy tắc còn giữ lại từ ADR một-ứng-dụng đã gỡ.

## Quyền sở hữu migration

- Migration của service nằm ở `services/<service>/src/main/resources/db/migration/<module>/`.
- Migration của `integration` nằm ở `libs/nitrogen-platform/src/main/resources/db/migration/integration/` và chạy trong mọi database của service.
- Tên file theo dạng `V<timestamp>__<module>_<description>.sql`.
- Version là duy nhất trong toàn bộ repository.
- Migration chỉ ghi vào schema của module sở hữu.
- Migration không bao giờ tham chiếu schema của service khác: schema đó nằm ở database khác.
- Tham chiếu giữa các schema trong cùng service chỉ được phép khi đã review và được liệt kê trong `FlywayMigrationOwnershipTest` của service. Hiện chưa có tham chiếu nào được duyệt.

Tham chiếu giữa service không được dùng khoá ngoại hay join database; association đối tượng JPA giữa module cũng bị cấm. Tham chiếu giữa service là cột `UUID` trần, đánh dấu trong Java bằng `@ModuleReference("<module>")`.

| Bên sở hữu | Tham chiếu logic | Cách giữ nhất quán |
|---|---|---|
| `practice.practice_attempts.user_id` | `identity.users(id)` | UUID lấy từ subject của token qua `AuthenticatedUser`; không có khoá ngoại, không tra trạng thái user ở mỗi request |

## Phụ thuộc giữa module

Khai báo trong `package-info.java` của từng module (`@ApplicationModule(allowedDependencies = ...)`) và được `ModularityTest` của từng service kiểm tra:

| Module | Phụ thuộc được phép |
|---|---|
| `identity` | `common`, `platform`, `administration::api`, `administration::dto`, `integration::api`, `integration::dto` |
| Mọi module nghiệp vụ khác | `common`, `platform` |

Một module chỉ được phụ thuộc vào module trong cùng service (cộng với `integration`, module mà service nào cũng có). `common` và `platform` là module mở từ thư viện dùng chung: shared kernel và hạ tầng kỹ thuật (security, messaging, outbox publisher, observability, scheduling).
