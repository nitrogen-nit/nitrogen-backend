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
| Sonar từ chối dữ liệu ngoài main, hoặc không xem được kết quả PR vào `dev` | Đúng với gói Free; `backend-sonar` chỉ chạy cho PR vào `main` và push `main`, còn coverage do `backend-coverage` kiểm tra. Xem mục bên dưới. |
| Sonar báo `HTTP 403` khi tải JRE metadata | `SONAR_TOKEN` hết hạn hoặc bị thu hồi. Tạo token mới ở SonarQube Cloud → **My Account → Access tokens**, rồi cập nhật secret `SONAR_TOKEN` của repository. |

## Giới hạn Sonar trên gói Free

Gói Free của SonarQube Cloud chỉ phân tích nhánh chính và PR có đích là nhánh chính. CI xử lý giới hạn này bằng hai job trong `.github/workflows/ci.yml`:

| Job | Chạy khi | Kiểm tra |
|---|---|---|
| `backend-coverage` | Mọi PR/push mà Backend CI chạy | `./mvnw verify`: toàn bộ test và ngưỡng JaCoCo |
| `backend-sonar` | PR vào `main` từ chính repository, push lên `main`, chạy thủ công trên `main` | Phân tích Sonar và Quality Gate |

Điều kiện của `backend-sonar`:

```yaml
if: >-
  (github.event_name == 'push' && github.ref == 'refs/heads/main') ||
  (github.event_name == 'pull_request' && github.base_ref == 'main' &&
   github.event.pull_request.head.repo.full_name == github.repository) ||
  (github.event_name == 'workflow_dispatch' && github.ref == 'refs/heads/main')
```

Trong branch rules, đặt `backend-coverage` là required check cho cả `dev` và `main`; chỉ đặt `backend-sonar` là required check cho `main`. Nếu `dev` vẫn yêu cầu `backend-sonar`, PR vào `dev` sẽ chờ một check không bao giờ chạy.

