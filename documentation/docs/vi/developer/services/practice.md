---
layout: default
permalink: /developer/services/practice.html
title: "Practice: lượt làm bài và dữ liệu chấm"
last_reviewed: 2026-12-21
lang: vi
ref: developer/services/practice
---

# Practice: lượt làm bài và dữ liệu chấm

Module `practice` là module nghiệp vụ duy nhất của `delivery` (cổng 8083, database `delivery_db`). Module giữ lượt làm bài (attempt), snapshot câu hỏi, câu trả lời và lịch sử chấm. Đặc tả API: `contracts/openapi/nitrogen-api.yaml`, tag `practice-attempts`.

## API

| Method và path | Hành vi |
|---|---|
| `POST /api/v1/practice-attempts` | Mở attempt mới cho người gọi, trả `201` và header `Location` |
| `GET /api/v1/practice-attempts?limit=20` | Tối đa 20 attempt gần nhất của người gọi, mới nhất trước |
| `GET /api/v1/practice-attempts/{attemptId}` | Đọc một attempt theo id |

Người gọi lấy từ `AuthenticatedUser.id`, không lấy từ body.

> **Yêu cầu bảo mật:** Mọi truy vấn attempt theo ID phải giới hạn theo `attemptId` và `userId` của principal. Không được sử dụng ID trong request để thay thế người gọi; trả `404` khi tài nguyên không thuộc người gọi.

## Mở attempt

```mermaid
sequenceDiagram
    participant C as Client
    participant W as Controller
    participant S as Practice service
    participant DB as delivery_db
    C->>W: POST attempt
    W->>S: start(userId, request)
    S->>DB: Tìm theo (userId, idempotencyKey)
    alt Đã có
        S-->>W: Attempt cũ
    else Chưa có
        S->>DB: Có attempt IN_PROGRESS cùng origin?
        S->>DB: INSERT, attemptNo = số attempt cùng origin + 1
        S-->>W: Attempt mới
    end
    W-->>C: 201 + Location
```

- Đã có attempt `IN_PROGRESS` cho cùng `originType`/`originId` → `409 ATTEMPT_ACTIVE_EXISTS`.
- Hai request đồng thời: unique index chặn bản ghi thứ hai; service đọc lại theo `idempotencyKey` hoặc trả `409`.
- Mọi kiểm tra tính hợp lệ của `originId` phải sử dụng contract/event hoặc HTTP API do authoring cung cấp, không truy vấn trực tiếp database của authoring.

Attempt được tạo với `status = IN_PROGRESS` và `gradingStatus = NOT_REQUIRED`. Các chuyển trạng thái phải tuân thủ use case và event contract tương ứng.

## Dữ liệu

Migration ở `services/delivery/src/main/resources/db/migration/practice/`. Khoá ngoại chỉ nằm trong schema `practice`; tham chiếu sang service khác là cột UUID không có khoá ngoại.

Sơ đồ database theo service ở [thiết kế hệ thống]({{ '/developer/architecture/overview.html' | relative_url }}).

| Bảng | Vai trò |
|---|---|
| `practice_attempts` | Header và trạng thái attempt; `user_id` → learner, `origin_id` → authoring |
| `attempt_items` | Snapshot câu hỏi lúc bắt đầu, để điểm không đổi khi nội dung có version mới |
| `exercise_responses` | Câu trả lời hiện tại của mỗi item, có `row_version` cho autosave |
| `grading_runs` | Lịch sử chấm, chấm lại, sửa điểm thủ công |
| `attempt_topic_results` | Điểm theo chủ đề của từng lần chấm |

Migration và versioning tuân thủ [quy định database]({{ '/developer/setup.html' | relative_url }}#database-và-migration).

## Test

| Test | Nội dung |
|---|---|
| `PracticeAttemptServiceTest` | Idempotency, attempt đang mở, `attemptNo` |
| `PracticeAttemptWebIntegrationTest` | API qua HTTP với database thật |
| `JsonSchemaContractTest` | JSON Schema trong `contracts/` |
| `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest` | Migration trên database trống, chỉ ghi schema của module |
| `ModularityTest`, `PracticeArchitectureTest` | Ranh giới module, quy tắc kiến trúc |
