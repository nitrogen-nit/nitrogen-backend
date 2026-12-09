---
layout: default
permalink: /developer/services/practice.html
title: "Practice: lượt làm bài và dữ liệu chấm"
last_reviewed: 2026-12-09
lang: vi
ref: developer/services/practice
---

# Practice: lượt làm bài và dữ liệu chấm

Module `practice` là module nghiệp vụ duy nhất của `learning-runtime` (cổng web 8083, database `runtime_db`). Module này giữ lượt làm bài (attempt) của học sinh, snapshot câu hỏi, câu trả lời và lịch sử chấm.

> **Trạng thái:** đã có API mở attempt và đọc attempt. Nộp bài, autosave câu trả lời, chấm điểm và kết quả theo chủ đề mới có schema, chưa có code.

## API hiện có

| Method và path | Hành vi | Nguồn `userId` |
|---|---|---|
| `POST /api/v1/practice-attempts` | Mở attempt mới, trả `201` và header `Location` | Subject của token |
| `GET /api/v1/practice-attempts?limit=20` | Tối đa 20 attempt gần nhất của chính người gọi, mới nhất trước | Subject của token |
| `GET /api/v1/practice-attempts/{attemptId}` | Đọc một attempt theo id | Không kiểm tra |

Đặc tả đầy đủ nằm trong `contracts/openapi/nitrogen-api.yaml`, tag `practice-attempts`.

> **Giới hạn bảo mật:** `GET /{attemptId}` chưa kiểm tra attempt có thuộc người gọi hay không, nên ai có token hợp lệ và biết id đều đọc được attempt của người khác (IDOR). Trước khi dùng với dữ liệu thật, service phải lọc theo cả `attemptId` và `userId` của người gọi, và trả `404` khi không khớp.

### Mở attempt

Body của `StartPracticeAttemptRequest`:

| Trường | Bắt buộc | Giá trị |
|---|---|---|
| `attemptKind` | Có | `TOPIC_PRACTICE`, `EXAM_PRACTICE`, `REVIEW` |
| `originType` | Có | `CURRICULUM_NODE`, `EXAM_VARIANT`, `CUSTOM_SET` |
| `originId` | Có | UUID của đối tượng gốc (nút chương trình, mã đề, bộ câu tự chọn) |
| `idempotencyKey` | Không | Tối đa 100 ký tự |
| `deadlineAt` | Không | Thời điểm hết giờ, dùng cho thi thử |

`PracticeAttemptService.start` áp dụng các quy tắc sau:

1. Gửi lại cùng `idempotencyKey` của cùng người dùng thì nhận lại attempt cũ, không tạo attempt mới.
2. Mỗi người dùng chỉ có một attempt `IN_PROGRESS` cho mỗi cặp `originType`/`originId`. Mở thêm trả `409` với mã `ATTEMPT_ACTIVE_EXISTS`.
3. `attemptNo` bằng số attempt đã có của cặp người dùng–origin cộng một.
4. Khi hai request đến đồng thời, unique index trong database chặn bản ghi thứ hai; service đọc lại theo `idempotencyKey` hoặc trả `409`.

`originId` hiện chưa được kiểm tra: learning-runtime tin giá trị client gửi. Theo ADR 0004, việc kiểm tra sau này phải đi qua event hoặc HTTP của content, không đọc database của content.

## Trạng thái attempt

| Trường | Giá trị |
|---|---|
| `status` | `IN_PROGRESS`, `SUBMITTED`, `COMPLETED`, `EXPIRED`, `CANCELLED` |
| `gradingStatus` | `NOT_REQUIRED`, `PENDING_AUTO`, `PENDING_MANUAL`, `PARTIALLY_GRADED`, `GRADED`, `FAILED` |
| `scoreFinal` | `true` khi điểm đã chốt và không còn lần chấm nào đang chạy |

Attempt mới luôn ở `IN_PROGRESS` / `NOT_REQUIRED`. Chưa có code chuyển sang các trạng thái khác.

## Dữ liệu

Migration nằm ở `services/learning-runtime/src/main/resources/db/migration/practice/`. Mọi khoá ngoại đều nằm trong schema `practice`; tham chiếu sang service khác là cột UUID không có khoá ngoại.

```mermaid
erDiagram
  practice_attempts ||--o{ attempt_items : "attempt_id"
  attempt_items ||--o| exercise_responses : "attempt_item_id"
  practice_attempts ||--o{ grading_runs : "attempt_id"
  grading_runs |o--o{ grading_runs : "supersedes_run_id"
  grading_runs ||--o{ attempt_topic_results : "grading_run_id, attempt_id"
```

| Bảng | Vai trò | Tham chiếu logic sang service khác |
|---|---|---|
| `practice_attempts` | Header và trạng thái của một lượt làm bài | `user_id` → identity (core), `origin_id` → content (service) |
| `attempt_items` | Snapshot câu hỏi tại lúc bắt đầu, để điểm không đổi khi nội dung có version mới | `exercise_version_id`, `stimulus_version_id`, `assessment_item_id`, `scoring_policy_version_id` → content (service) |
| `exercise_responses` | Câu trả lời hiện tại của mỗi item, có `row_version` cho autosave | |
| `grading_runs` | Lịch sử chấm, chấm lại và sửa điểm thủ công; `supersedes_run_id` trỏ tới lần chấm bị thay thế | |
| `attempt_topic_results` | Điểm theo chủ đề của từng lần chấm, nguồn cho progress (core) | `topic_node_id` → content (service) |

Các index quan trọng:

| Index | Mục đích |
|---|---|
| `uk_attempt_active_origin` | Một attempt `IN_PROGRESS` cho mỗi người dùng và origin |
| `uk_attempt_idempotency` | Một attempt cho mỗi người dùng và `idempotency_key` |
| `uk_attempt_origin` | `attempt_no` không trùng trong cùng người dùng và origin |
| `idx_attempt_auto_submit` | Tìm attempt quá `deadline_at` để tự nộp |
| `idx_attempt_pending_grading` | Tìm attempt đã nộp đang chờ chấm |

Migration còn ghi các điểm chưa chốt bằng nhãn `TODO(BL-xx)`, ví dụ cách sinh `run_number` an toàn khi chấm lại song song và ý nghĩa cột `weight`. Giải quyết các điểm này trước khi viết code chấm điểm.

## Giao tiếp với service khác

Practice là module duy nhất trong learning-runtime nên không công bố facade `api` nào. Service khác lấy dữ liệu attempt qua HTTP hoặc event, không gọi Java trực tiếp ([ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }})). Các facade cũ (`PracticeAttemptQueryApi`, `PracticeGradingApi`, `AttemptTopicResultApi`) đã bị gỡ vì không còn module nào cùng tiến trình gọi tới; khi Progress cần kết quả theo chủ đề, đường đi dự kiến là event sau mỗi lần chấm.

## Test

| Test | Nội dung |
|---|---|
| `PracticeAttemptServiceTest` | Quy tắc idempotency, attempt đang mở và `attemptNo` |
| `PracticeAttemptWebIntegrationTest` | API qua HTTP với database thật |
| `JsonSchemaContractTest` | JSON Schema trong `contracts/` có trên classpath, nhận payload mẫu và từ chối trường lạ |
| `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest` | Migration chạy trên database trống và chỉ ghi vào schema của module |
| `ModularityTest`, `PracticeArchitectureTest` | Ranh giới module và quy tắc kiến trúc |
