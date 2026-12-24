# Contract changelog

Lịch sử mọi thay đổi contract. Đây là hồ sơ để tra cứu khi regrade dữ liệu cũ:
bản ghi `raw_response` ghi hôm nay còn nằm trong DB nhiều năm (§14.2 — archive
lạnh, không purge tuỳ tiện), nên contract sinh ra nó phải còn đọc được.

## Quy tắc (§13.3)

- KHÔNG đổi ngữ nghĩa của một `schema_version` đã phát hành. Cần đổi thì tạo
  version mới và viết adapter đọc version cũ.
- Thêm field tuỳ chọn: không phá vỡ tương thích.
- Đổi kiểu, đổi tên, bỏ field bắt buộc, thu hẹp tập giá trị: **breaking**.
- `answer-spec/` và `scoring-rule/` KHÔNG được đóng gói vào client cho web (§18).

## Chưa phát hành

- `responses/single-choice.v1.json` — khởi tạo
- `responses/true-false-group.v1.json` — khởi tạo
- `responses/quantity.v1.json` — khởi tạo
- `messages/identity.user-registered.v1.json` — khởi tạo (NIT-20)
- `messages/identity.email-verification-requested.v1.json` — khởi tạo (NIT-20)
- `messages/core.user-provisioned.v1.json` — khởi tạo
- `messages/core.user-status-changed.v1.json` — khởi tạo
- `openapi/learner-internal-api.yaml` — khởi tạo: `GET /internal/v1/accounts/lookup`, `GET /internal/v1/accounts`; mã lỗi `ACCOUNT_NOT_FOUND`
- `fixtures/messages/` — message mẫu (cả envelope) của `core.user-provisioned.v1` và `core.user-status-changed.v1`, dùng trong contract test
- OpenAPI: `GET /api/v1/me`; scheme `bearerAuth`; 401 và 503 có body ProblemDetail (`UNAUTHENTICATED`, `SERVICE_UNAVAILABLE`)
- OpenAPI: `/api/v1/practice-attempts/**` khai báo 503 và body ProblemDetail của 401, đúng với hành vi hiện có
- OpenAPI: `/api/v1/admin/users/**` (NIT-111); mã lỗi `ADMIN_SELF_CHANGE`, `ROLE_INHERITED`
- OpenAPI: `roles` của `GET /api/v1/me` lấy từ access token, chỉ gồm `STUDENT`, `TEACHER`, `ADMIN`
- OpenAPI: `GET /api/v1/practice-attempts/{attemptId}` khai báo 400; tham số thiếu hoặc sai kiểu trả 400 `VALIDATION_FAILED` thay vì 500
- OpenAPI: `POST /api/v1/auth/registrations`, `POST /api/v1/auth/email-verifications` (NIT-20)
