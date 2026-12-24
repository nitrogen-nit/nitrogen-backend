---
permalink: /admin/troubleshooting.html
layout: default
title: "Xử lý sự cố"
last_reviewed: 2026-12-09
lang: vi
ref: admin/troubleshooting
---

# Xử lý sự cố

Đối chiếu service, profile và database đang dùng trước khi xử lý. Không reset volume chứa dữ liệu cần giữ.

## Hiện tượng thường gặp

| Hiện tượng | Kiểm tra / cách xử lý |
|---|---|
| `zsh: command not found: docker` trên macOS | Mở Docker Desktop; nếu CLI chưa có trong PATH, dùng `export PATH="/Applications/Docker.app/Contents/Resources/bin:$PATH"` trong terminal hiện tại, rồi kiểm tra `docker version`. Script local có cơ chế tìm CLI tại vị trí này. |
| Không kết nối được Docker daemon | Khởi động Docker Desktop/Engine, kiểm tra `docker info` và `docker context show`. |
| PostgreSQL `Connection refused` | Kiểm tra container `postgres` healthy, port `5432` và JDBC URL. Backend trên máy dùng `localhost`; backend Compose dùng `postgres`. |
| Đã đổi password trong `.env.local` nhưng DB vẫn từ chối | Volume PostgreSQL đã khởi tạo giữ credentials cũ. Đổi mật khẩu trong database hoặc dùng credentials đúng; sửa biến bootstrap không đổi mật khẩu trong volume hiện có. |
| RabbitMQ `AmqpConnectException` | Kiểm tra container, port AMQP `5672`, hostname và credentials. Port `15672` là giao diện quản trị, không phải AMQP. |
| Cổng `8081`–`8084` đang được dùng | Dừng container của service đó trước khi chạy IntelliJ, hoặc cấu hình port khác qua `NITROGEN_WEB_PORT`. |
| `/` hoặc `/health` trả `401` | Dùng `/actuator/health/readiness` hoặc Swagger; kiểm tra phần xác thực ở trên. |
| Flyway checksum mismatch | Đối chiếu migration với phiên bản đã chạy, khôi phục file gốc và thêm migration mới. Không tự `repair` lịch sử database dùng chung. |
| Hibernate schema validation thất bại | Kiểm tra đúng database/profile và migration mới đã chạy; không chuyển sang `ddl-auto=update` để che lỗi. |
| Testcontainers không tìm thấy Docker | Kiểm tra Docker daemon và context trong cùng môi trường terminal/IDE chạy test. |
| JaCoCo không đạt sau khi chỉ chạy một nhóm test | Chạy `clean verify` với toàn bộ test; đọc report và bổ sung test cho nhánh logic thiếu. |
| Sonar từ chối dữ liệu ngoài main, hoặc không xem được kết quả PR vào `dev` | Xem điều kiện của job `sonar` và `sonar-libs` trong Backend CI. JaCoCo chạy ở bước `verify` của các module bị ảnh hưởng. |
| Sonar báo `HTTP 403` khi tải JRE metadata | `SONAR_TOKEN` hết hạn hoặc bị thu hồi. Tạo token mới ở SonarQube Cloud → **My Account → Access tokens**, rồi cập nhật secret `SONAR_TOKEN` của repository. |

## Điều kiện chạy Sonar và coverage

Workflow `.github/workflows/ci.yml` dùng `changes` để chọn module bị ảnh hưởng. Job `libs` và matrix `service` chạy Maven `verify` cùng ngưỡng JaCoCo. `sonar` và `sonar-libs` cần job kiểm thử tương ứng thành công và chỉ chạy ở push `main`, PR vào `main` từ cùng repo hoặc manual dispatch trên `main`. Job `ci-result` tổng hợp trạng thái workflow. Xem [kiểm thử và phát hành]({{ '/developer/testing-and-release.html' | relative_url }}).

## Lỗi xác thực và đồng bộ tài khoản

| Triệu chứng | Điểm kiểm tra |
|---|---|
| `401 UNAUTHENTICATED` sau khi login | Kiểm issuer/audience, expiry và `azp`. Đối với delivery, hoàn thành `GET /api/v1/me` trước để learner có link theo `(iss, sub)`. |
| `503 SERVICE_UNAVAILABLE` ở API có bearer token | Kiểm log tải JWKS hoặc `Cannot verify account state with learner`. Xác nhận learner, Keycloak và secret của client gọi API nội bộ. |
| Account replica trễ hoặc thiếu | Kiểm worker, `<service>.known-users.v1`, retry/DLQ, và `verified_at` trong database đúng service. Xem [account projection]({{ '/developer/architecture/messaging.html' | relative_url }}#account-projection). |
