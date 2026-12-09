---
permalink: /developer/decisions/0004-microservice-split.html
layout: default
title: "0004 Tách thành bốn service"
lang: vi
ref: developer/decisions/0004-microservice-split
---

# 0004 Tách thành bốn service

## Trạng thái

Accepted. ADR cũ về một ứng dụng duy nhất đã được gỡ. Quy tắc đóng gói module
được duy trì trong [module ownership]({{ '/developer/architecture/module-ownership.html' | relative_url }});
tham chiếu và transaction cục bộ theo ADR 0002–0003.

## Bối cảnh

Nitrogen từng là một ứng dụng Spring Boot với 12 module nghiệp vụ, mỗi module sở
hữu một schema PostgreSQL trong cùng một database. Kiến trúc đích gom các module
đó thành bốn service nghiệp vụ: Identity, Authoring, Practice và Learning, mỗi
service có database riêng.

Lúc tách, chỉ `identity`, `administration`, `integration` và `practice` có code
chạy thật. Có hai điểm phụ thuộc vượt qua ranh giới service tương lai:

- `practice` gọi `identity.api.IdentityQueryApi.exists(userId)` trong cùng tiến trình trước khi mở attempt.
- `practice.practice_attempts.user_id` có khoá ngoại tới `identity.users(id)`.

## Quyết định

Repository trở thành Maven multi-module:

| Maven module | Nội dung |
|---|---|
| `libs/nitrogen-common` | `vn.nitrogen.common`: shared kernel |
| `libs/nitrogen-platform` | `vn.nitrogen.platform` và `vn.nitrogen.integration` (outbox, processed messages), `nitrogen-defaults.yml`, migration của `integration` |
| `libs/nitrogen-test-support` | `nitrogen.testing.*`: Testcontainers base, test profile, quy tắc ArchUnit và Flyway |
| `services/identity-service` | `identity`, `administration` |
| `services/authoring-service` | `curriculum`, `chemistry`, `content`, `assessment`, `examination`, `simulation` |
| `services/practice-service` | `practice` |
| `services/learning-service` | `progress`, `flashcard` |

Quy tắc:

1. **Mỗi service một database.** Database local: `nitrogen_identity`,
   `nitrogen_authoring`, `nitrogen_practice`, `nitrogen_learning`. Mỗi database có
   `flyway_history` riêng. Migration của service chỉ được tạo và tham chiếu schema
   của module thuộc service đó; schema `integration` được thư viện platform tạo
   trong mọi database.
2. **Không có Maven dependency giữa các service.** Service chỉ dùng chung `libs/*`.
   Gọi giữa service đi qua event (outbox → RabbitMQ) hoặc HTTP.
3. **Outbox riêng cho từng service.** Module `integration` chuyển vào
   `nitrogen-platform`, nên mỗi service ghi `outbox_events` và
   `processed_messages` trong database của mình và publish sau commit, theo ADR 0003.
4. **Audit và security event nằm ở Identity.** `administration` đi cùng
   `identity`, nơi duy nhất gọi nó hiện nay. Service khác cần audit sau này thì
   hoặc có bảng audit riêng, hoặc publish event để Identity tiêu thụ; đó là một
   quyết định riêng.
5. **Practice tin vào token.** User id lấy từ claim `sub` của request đã xác thực
   (`AuthenticatedUser.id(...)` trong platform). Practice không còn hỏi Identity
   user có tồn tại hay không, `StartPracticeAttemptRequest` không còn trường
   `userId`, `GET /api/v1/practice-attempts` liệt kê attempt của chính người gọi,
   và khoá ngoại `fk_attempt_user` bị gỡ. `@ModuleReference("identity")` trên
   `PracticeAttempt.userId` được giữ để ghi lại tham chiếu logic.
6. **Cấu hình dùng chung.** `nitrogen-defaults.yml` trong thư viện platform chứa
   những gì trước đây nằm trong `application*.yml`, gộp thành một file nhiều
   document. `application.yml` của từng service import file này và chỉ khai báo
   `nitrogen.service.{name,database,web-port,worker-port}`, riêng Identity khai
   báo thêm `nitrogen.security.public-post-endpoints`. Giá trị được import thắng
   giá trị của file import, nên khác biệt giữa các service phải đi qua các
   placeholder này.
7. **Simulation tạm nằm ở Authoring** (phần định nghĩa). Nếu xuất hiện phần chạy
   thí nghiệm, đó là ứng viên cho Learning; việc tách cần ADR riêng.

Tên package không đổi, nên `vn.nitrogen.<module>` giữ nguyên và Spring Modulith
vẫn kiểm ranh giới module bên trong từng service.

## Hệ quả

- Bốn image: `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`, build từ một
  `Dockerfile` với `--build-arg SERVICE=<service>`.
- Compose local chạy bốn container service trên cổng 8081–8084, dùng một
  container PostgreSQL chứa bốn database (`scripts/postgres-init`). Volume local
  có sẵn không tự chạy lại script khởi tạo database. Hãy giữ dữ liệu cần thiết rồi
  tạo và migrate database một cách tường minh; reset chỉ là lựa chọn khi dữ liệu
  local không cần giữ.
- `V202608301000__practice_attempt_runtime.sql` đã bị sửa để bỏ khoá ngoại. Việc
  này chỉ chấp nhận được vì mọi service khởi đầu từ database mới. Môi trường nào
  đã chạy phiên bản cũ phải được migrate bằng cách chép schema practice sang
  `nitrogen_practice` rồi bỏ `fk_attempt_user` ở đó; Flyway sẽ báo lệch checksum
  trên database dùng chung cũ, điều này là dự kiến và không được sửa tại chỗ.
- Practice cần một issuer tin cậy thoả hợp đồng subject là UUID và cấu hình
  `spring.security.oauth2.resourceserver.jwt.*`. Identity chưa phát token; dùng
  một issuer bên ngoài đòi hỏi quyết định rõ về ánh xạ định danh và subject. JWT
  resource server tự bật khi có bean `JwtDecoder`.
- Ngưỡng coverage giờ áp dụng theo từng Maven module.
- Endpoint GET attempt theo id hiện chưa kiểm tra chủ sở hữu. Chính sách role/
  authority, kiểm tra audience và hành vi CSRF cho thao tác ghi dùng bearer token
  vẫn là việc cần làm tiếp; việc tách service không tự đem lại các bảo đảm đó.

## Phương án đã cân nhắc

- **Monolith có hình dạng service** (cùng các Maven module, một đơn vị triển khai):
  rẻ hơn khi vận hành, nhưng giữ database dùng chung và không giúp luyện các bài
  toán về mạng, giao nhận message và nhất quán dữ liệu mà việc tách hướng tới.
- **Practice gọi HTTP sang Identity** để kiểm user tồn tại: giữ được việc kiểm
  tra, nhưng làm việc mở attempt phụ thuộc vào Identity đang chạy mà không có bảo
  đảm toàn vẹn của khoá ngoại. Bỏ lệnh gọi này cũng bỏ luôn việc kiểm tra trạng
  thái hiện tại; một token hợp lệ không chứng minh tài khoản vẫn đang hoạt động.
- **Tách administration thành service riêng**: thêm một đơn vị triển khai nhận
  event từ mọi service; quá sớm khi Identity là nguồn duy nhất.

## Kiểm soát

- `FlywayMigrationOwnershipTest` của từng service kiểm migration theo
  `NitrogenModules.SERVICE_MODULES`, không có tham chiếu giữa schema nào được duyệt.
- `MigrateFromEmptyDbTest` của từng service (qua `AbstractMigrateFromEmptyDbTest`)
  khẳng định database của service không chứa schema của service khác.
- `ModularityTest` của từng service chạy `ApplicationModules.verify()` cho các
  module của nó; `GlobalArchitectureTest` chạy các quy tắc ArchUnit dùng chung.
