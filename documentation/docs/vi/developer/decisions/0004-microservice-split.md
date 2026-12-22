---
permalink: /developer/decisions/0004-microservice-split.html
layout: default
title: "0004 Tách thành các service"
lang: vi
ref: developer/decisions/0004-microservice-split
---

# 0004 Tách thành các service

## Trạng thái

Accepted. ADR cũ về một ứng dụng duy nhất đã được gỡ. Quy tắc đóng gói module
được duy trì trong [module ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }});
tham chiếu và transaction cục bộ theo ADR 0002–0003.

Service được đặt tên theo năng lực nghiệp vụ mà nó sở hữu:

| Service | Module nghiệp vụ |
|---|---|
| `learner` | identity, administration, progress, flashcard |
| `authoring` | curriculum, chemistry, content, assessment, examination, simulation |
| `delivery` | practice |
| `notification` | email |

Cặp `authoring` / `delivery` theo cách chia của IMS QTI: một hệ soạn và xuất bản
đề, một hệ giao đề, nhận bài và chấm. Một tên dùng thống nhất cho thư mục
`services/<tên>`, artifactId, `spring.application.name`, database `<tên>_db` và
image; tên là một danh từ nghiệp vụ, kebab-case, không trùng tên module bên trong.
Database local đổi thành `learner_db`, `authoring_db`, `delivery_db`, `notification_db`. Ranh giới
module và các quy tắc dưới đây không đổi.

Quy tắc định danh: ánh xạ `(iss, sub)` qua `AccountResolver`, vì `sub` của Keycloak không phải `users.id` và token hợp lệ không cho biết tài khoản còn hoạt động. Chi tiết ở
[authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}).

## Bối cảnh

Nitrogen từng là một ứng dụng Spring Boot với 12 module nghiệp vụ, mỗi module sở
hữu một schema PostgreSQL trong cùng một database. Kiến trúc đích gom các module
đó thành các service nghiệp vụ `learner`, `authoring`,
`delivery` và `notification`, mỗi service có database riêng; đăng nhập
do Keycloak đảm nhận.

Các điểm phụ thuộc cần được xử lý ở ranh giới service bao gồm:

- `practice` gọi `identity.api.IdentityQueryApi.exists(userId)` trong cùng tiến trình trước khi mở attempt.
- `practice.practice_attempts.user_id` có khoá ngoại tới `identity.users(id)`.

## Quyết định

Repository trở thành Maven multi-module:

| Maven module | Nội dung |
|---|---|
| `libs/nitrogen-common` | `vn.nitrogen.common`: shared kernel |
| `libs/nitrogen-platform` | `vn.nitrogen.platform` và `vn.nitrogen.integration` (outbox, processed messages), `nitrogen-defaults.yml`, migration của `integration` |
| `libs/nitrogen-test-support` | `nitrogen.testing.*`: Testcontainers base, test profile, quy tắc ArchUnit và Flyway |
| `services/learner` | `identity`, `administration`, `progress`, `flashcard` |
| `services/authoring` | `curriculum`, `chemistry`, `content`, `assessment`, `examination`, `simulation` |
| `services/delivery` | `practice` |
| `services/notification` | `email` |

Keycloak chạy như thành phần hạ tầng riêng, với database `keycloak_db`. Module của `notification` tên là `email` để không trùng tên service.

Quy tắc:

1. **Mỗi service một database.** Database local: `learner_db`,
   `authoring_db`, `delivery_db`. Mỗi database có
   `flyway_history` riêng. Migration của service chỉ được tạo và tham chiếu schema
   của module thuộc service đó; schema `integration` được thư viện platform tạo
   trong mọi database.
2. **Không có Maven dependency giữa các service.** Service chỉ dùng chung `libs/*`.
   Gọi giữa service đi qua event (outbox → RabbitMQ) hoặc HTTP.
3. **Outbox riêng cho từng service.** Module `integration` chuyển vào
   `nitrogen-platform`, nên mỗi service ghi `outbox_events` và
   `processed_messages` trong database của mình và publish sau commit, theo ADR 0003.
4. **Audit và security event nằm ở learner.** `administration` đi cùng
   `identity` vì đây là cùng một bounded context. Service khác cần audit thì
   hoặc có bảng audit riêng, hoặc publish event để learner tiêu thụ; đó là một
   quyết định riêng.
5. **Service không gọi learner để biết người gọi.** User id của request đã xác thực
   đọc qua `AuthenticatedUser.id(...)` trong platform; `AccountResolver` ánh xạ
   `(iss, sub)` của token thành `users.id` và trạng thái tài khoản. Module practice không còn hỏi identity
   user có tồn tại hay không, `StartPracticeAttemptRequest` không còn trường
   `userId`, `GET /api/v1/practice-attempts` liệt kê attempt của chính người gọi,
   và khoá ngoại `fk_attempt_user` bị gỡ. `@ModuleReference("identity")` trên
   `PracticeAttempt.userId` được giữ để ghi lại tham chiếu logic.
6. **Cấu hình dùng chung.** `nitrogen-defaults.yml` trong thư viện platform chứa
   những gì trước đây nằm trong `application*.yml`, gộp thành một file nhiều
   document. `application.yml` của từng service import file này và chỉ khai báo
   `nitrogen.service.{name,database,web-port,worker-port}`, riêng learner khai
   báo thêm `nitrogen.security.public-post-endpoints`. Giá trị được import thắng
   giá trị của file import, nên khác biệt giữa các service phải đi qua các
   placeholder này.
7. **Simulation definitions thuộc authoring.** Các chức năng thực thi mô phỏng có thể được tách theo boundary runtime sau một ADR riêng.

Tên package không đổi, nên `vn.nitrogen.<module>` giữ nguyên và Spring Modulith
vẫn kiểm ranh giới module bên trong từng service.

## Hệ quả

- Mỗi service một image: `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`, build từ một
  `Dockerfile` với `--build-arg SERVICE=<service>`.
- Compose local chạy một container cho mỗi service trên cổng 8081–8084, dùng một
  container PostgreSQL chứa database của từng service (`scripts/postgres-init`). Mỗi database
  có role `<service>_owner` (Flyway) và `<service>_app` (runtime, không DDL) riêng. Volume local
  có sẵn không tự chạy lại script khởi tạo database. Hãy giữ dữ liệu cần thiết rồi
  tạo và migrate database một cách tường minh; reset chỉ là lựa chọn khi dữ liệu
  local không cần giữ.
- Khi tách dữ liệu từ database dùng chung sang các database riêng, migration phải giữ dữ liệu và thay khóa ngoại xuyên service bằng tham chiếu UUID logic. Không sửa migration Flyway đã áp dụng trên môi trường dùng chung; dùng migration mới và kiểm tra checksum.
- Keycloak phát token; mỗi service bật JWT resource server khi có
  `nitrogen.security.jwt.issuer-uri` và tự kiểm token bằng JWKS.
- Ngưỡng coverage áp dụng theo từng Maven module.
- Tách service không tự đem lại kiểm tra chủ sở hữu, phân quyền theo role hay
  kiểm audience; mỗi service phải áp dụng chúng qua thư viện platform.

## Phương án đã cân nhắc

- **Monolith có hình dạng service** (cùng các Maven module, một đơn vị triển khai):
  rẻ hơn khi vận hành, nhưng giữ database dùng chung và không giúp luyện các bài
  toán về mạng, giao nhận message và nhất quán dữ liệu mà việc tách hướng tới.
- **delivery gọi HTTP sang learner** để kiểm user tồn tại: giữ được việc kiểm
  tra, nhưng làm việc mở attempt phụ thuộc vào learner đang chạy mà không có bảo
  đảm toàn vẹn của khoá ngoại. Bỏ lệnh gọi này cũng bỏ luôn việc kiểm tra trạng
  thái hiện tại; một token hợp lệ không chứng minh tài khoản vẫn đang hoạt động.
- **Tách administration thành service riêng**: thêm một đơn vị triển khai nhận
  event từ mọi service; quá sớm khi learner là nguồn duy nhất.

## Kiểm soát

- `FlywayMigrationOwnershipTest` của từng service kiểm migration theo
  `NitrogenModules.SERVICE_MODULES`, không có tham chiếu giữa schema nào được duyệt.
- `MigrateFromEmptyDbTest` của từng service (qua `AbstractMigrateFromEmptyDbTest`)
  khẳng định database của service không chứa schema của service khác.
- `ModularityTest` của từng service chạy `ApplicationModules.verify()` cho các
  module của nó; `GlobalArchitectureTest` chạy các quy tắc ArchUnit dùng chung.
