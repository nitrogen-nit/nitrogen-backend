---
layout: default
permalink: /developer/services/practice.html
title: "Practice: lượt làm bài và dữ liệu chấm"
last_reviewed: 2026-12-15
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

> **Giới hạn bảo mật:** `GET /{attemptId}` không kiểm attempt có thuộc người gọi hay không, nên ai có token hợp lệ và biết id đều đọc được attempt của người khác. Service phải lọc theo cả `attemptId` và `userId`, trả `404` khi không khớp.

## Mở attempt

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant W as PracticeAttemptController
    participant S as PracticeAttemptService
    participant DB as delivery_db
    C->>W: POST attemptKind, originType, originId, idempotencyKey?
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
- `originId` không được kiểm tra; nếu cần, kiểm qua event hoặc HTTP của authoring, không đọc database của authoring.

Attempt mới luôn ở `status = IN_PROGRESS`, `gradingStatus = NOT_REQUIRED`; không API nào chuyển sang trạng thái khác.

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

Các điểm còn mở trong migration được đánh dấu `TODO(BL-xx)`.

## Test

| Test | Nội dung |
|---|---|
| `PracticeAttemptServiceTest` | Idempotency, attempt đang mở, `attemptNo` |
| `PracticeAttemptWebIntegrationTest` | API qua HTTP với database thật |
| `JsonSchemaContractTest` | JSON Schema trong `contracts/` |
| `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest` | Migration trên database trống, chỉ ghi schema của module |
| `ModularityTest`, `PracticeArchitectureTest` | Ranh giới module, quy tắc kiến trúc |
