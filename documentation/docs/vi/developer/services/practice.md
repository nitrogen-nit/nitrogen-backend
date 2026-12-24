---
layout: default
permalink: /developer/services/practice.html
title: "Practice: lượt làm bài và dữ liệu chấm"
last_reviewed: 2026-12-25
lang: vi
ref: developer/services/practice
---

# Practice: lượt làm bài và dữ liệu chấm

Delivery sở hữu schema `practice` trong `delivery_db` và cung cấp ba operation để tạo và đọc lượt luyện tập. Contract công khai là `contracts/openapi/nitrogen-api.yaml`, tag `practice-attempts`. Learner cung cấp business UUID thông qua account resolver và bản sao. Các operation practice hiện không gọi authoring để lấy question snapshot.

## API đã triển khai

| Operation | Quyền và kết quả |
|---|---|
| `POST /api/v1/practice-attempts` | `@AuthenticatedEndpoint`. Tạo hoặc trả attempt đã có cùng idempotency key, `201` với `Location` và `PracticeAttemptSummary`. Trả `409 ATTEMPT_ACTIVE_EXISTS` nếu origin đã có attempt đang mở. |
| `GET /api/v1/practice-attempts?limit=20` | `@AuthenticatedEndpoint`. Danh sách theo UUID của người gọi, mới nhất trước. `limit` từ 1 đến 20 mặc định 20. |
| `GET /api/v1/practice-attempts/{attemptId}` | `@AuthenticatedEndpoint`. Tra theo id, áp dụng owner policy trước khi map DTO. Thiếu record hoặc sai owner đều trả `404 ATTEMPT_NOT_FOUND`, kể cả caller có role ADMIN. |

`StartPracticeAttemptRequest` có `attemptKind`, `originType`, `originId`, `idempotencyKey` và `deadlineAt`. Controller lấy `userId` qua `AuthenticatedUser.id`, hoặc principal đầy đủ qua `AuthenticatedUser.principal`. Giá trị owner là `NitrogenPrincipal.userId()` sau resolve từ `(iss, sub)`.

## Thiết kế nội bộ

| Package gốc `services/delivery/src/main/java/vn/nitrogen/practice/` | Thành phần |
|---|---|
| `web` | `PracticeAttemptController` trong profile `web` bind request, chạy Bean Validation, đọc principal và dựng `Location`. |
| `service` | `PracticeAttemptService.start` mở transaction ghi. `findById` và `findRecentByUser` dùng read-only transaction mặc định. DTO mapper là `toSummary`. `PracticeAttemptAccessPolicy` override `canRead` và `denied` để giữ riêng tư. |
| `domain` | `PracticeAttempt`, các enum `AttemptKind`, `OriginType`, `AttemptStatus`, `GradingStatus`. Entity có `@Version` và callback thời gian, giữ `userId` UUID logic với `@ModuleReference("identity")`. |
| `repository` | `PracticeAttemptRepository` kế thừa Spring Data JPA và khai báo các query theo owner, origin, idempotency key và trạng thái. |
| `dto` | Request có constraint và summary trả các thuộc tính hiện công bố. |
| Cấu hình và migration | `services/delivery/src/main/resources/application.yml` import platform và replica. Security chung xác thực trước controller. `db/migration/practice` tạo schema và tables. Các test schema đảm bảo quyền sở hữu. |

```mermaid
flowchart LR
    JWT["JWT filter + KnownUserAccountResolver"] --> P["NitrogenPrincipal"]
    P --> C["PracticeAttemptController"]
    C --> S["PracticeAttemptService"]
    S --> A["PracticeAttemptAccessPolicy"]
    S --> R["PracticeAttemptRepository"]
    R --> DB[("delivery_db · practice")]
    S --> D["PracticeAttemptSummary"]
    D --> C
```

```mermaid
classDiagram
    class PracticeAttemptController {
        +start(authentication, request)
        +findById(authentication, attemptId)
        +findRecentByUser(authentication, limit)
    }
    class PracticeAttemptService {
        +start(userId, request)
        +findById(attemptId, principal)
        +findRecentByUser(userId, limit)
    }
    class PracticeAttemptAccessPolicy {
        +canRead(principal, attempt)
        #denied()
    }
    PracticeAttemptController --> PracticeAttemptService
    PracticeAttemptController --> AuthenticatedUser
    PracticeAttemptService --> PracticeAttemptAccessPolicy
    PracticeAttemptService --> PracticeAttemptRepository
    PracticeAttemptRepository --> PracticeAttempt
    PracticeAttemptAccessPolicy --|> AccessPolicy
    PracticeAttemptService --> PracticeAttemptSummary
```

## Mở attempt

```mermaid
sequenceDiagram
    actor C as Client đã xác thực
    participant W as PracticeAttemptController
    participant S as PracticeAttemptService
    participant R as PracticeAttemptRepository
    participant D as delivery_db
    C->>W: POST /api/v1/practice-attempts
    W->>S: start(AuthenticatedUser.id, request)
    Note over S: Parse enum và chuẩn hóa idempotency key
    S->>R: findByUserIdAndIdempotencyKey nếu có key
    R->>D: SELECT theo owner và key
    alt Có attempt theo key
        S-->>W: toSummary của attempt cũ
    else Chưa có
        S->>R: existsByUserIdAndOriginTypeAndOriginIdAndStatus
        alt Đã có IN_PROGRESS
            S-->>W: ATTEMPT_ACTIVE_EXISTS · 409
        else Có thể tạo
            S->>R: countByUserIdAndOriginTypeAndOriginId
            S->>R: saveAndFlush(PracticeAttempt)
            R->>D: INSERT · IN_PROGRESS / NOT_REQUIRED
            S-->>W: Summary sau transaction thành công
        end
    end
    Note over W: Khi thành công dựng 201 và Location
```

```mermaid
flowchart TD
    A["Principal và request hợp lệ"] --> P["Parse enum, strip idempotency key"]
    P --> Q{"Có attempt theo owner + key?"}
    Q -->|Có| H["201 + Location của attempt đã có"]
    Q -->|Chưa| X{"Cùng origin có IN_PROGRESS?"}
    X -->|Có| B["409 ATTEMPT_ACTIVE_EXISTS"]
    X -->|Chưa| W["Tính attemptNo = count + 1 và saveAndFlush"]
    W -->|Commit| Y["201 + Location của attempt mới"]
    W -->|Vi phạm constraint| R["Code thử tra lại theo idempotency key trong transaction hiện tại"]
    R -->|Đọc được| H
    R -->|Truy vấn thành công nhưng rỗng| B
    R -->|Transaction DB đã lỗi| E["Có thể lỗi runtime · cần kiểm thử đồng thời"]
```

Unique index bảo vệ một attempt active theo `(user_id,origin_type,origin_id)` và idempotency key theo từng user. Replay được tra chỉ theo key và owner, không so nội dung request. Nhánh insert race gọi lại query trong cùng transaction sau `DataIntegrityViolationException`. Không coi đây là đảm bảo 201 hoặc 409 khi PostgreSQL đã abort transaction. Xem [đánh giá kiến trúc]({{ '/developer/architecture/overview.html' | relative_url }}).

## Liệt kê attempt

```mermaid
sequenceDiagram
    actor C as Client
    participant W as PracticeAttemptController
    participant S as PracticeAttemptService
    participant R as PracticeAttemptRepository
    C->>W: GET /api/v1/practice-attempts?limit=20
    W->>S: findRecentByUser(userId, limit)
    S->>R: findTop20ByUserIdOrderByStartedAtDesc(userId)
    R-->>S: Tối đa 20 entity của owner
    S-->>W: Áp limit rồi map summary
    W-->>C: 200 với danh sách, có thể rỗng
```

```mermaid
flowchart TD
    A["Principal hợp lệ"] --> Q{"limit nguyên và trong 1 đến 20?"}
    Q -->|Sai| V["400 VALIDATION_FAILED"]
    Q -->|Đúng hoặc mặc định 20| R["Query theo owner, started_at giảm dần"]
    R --> S["Giới hạn kết quả và map summary"]
    S --> P["200 danh sách"]
```

## Đọc một attempt

```mermaid
sequenceDiagram
    actor C as Client
    participant W as PracticeAttemptController
    participant S as PracticeAttemptService
    participant R as PracticeAttemptRepository
    participant A as PracticeAttemptAccessPolicy
    C->>W: GET /api/v1/practice-attempts/{attemptId}
    W->>S: findById(attemptId, principal)
    S->>R: findById
    alt Thiếu record
        S-->>W: ATTEMPT_NOT_FOUND
    else Tìm thấy record
        S->>A: requireRead
        alt Là owner
            S-->>W: toSummary
            W-->>C: 200
        else Khác owner
            A-->>S: ATTEMPT_NOT_FOUND
        end
    end
```

```mermaid
flowchart TD
    A["Principal hợp lệ"] --> U{"Bind được UUID?"}
    U -->|Không| V["400 VALIDATION_FAILED"]
    U -->|Có| R{"Repository tìm thấy attempt?"}
    R -->|Không| F["404 ATTEMPT_NOT_FOUND"]
    R -->|Có| O{"PracticeAttemptAccessPolicy cho owner đọc?"}
    O -->|Không| F
    O -->|Có| S["200 PracticeAttemptSummary"]
```

Dùng cùng error code cho missing và wrong owner giúp API giữ kín sự tồn tại của record. Truy vấn hiện tại lấy row theo id rồi kiểm owner trong service. Query list ràng buộc owner ngay ở repository. Account projection ở authentication layer bảo vệ trạng thái trước khi controller chạy. Xem [request lifecycle]({{ '/developer/security/authentication-and-authorization.html' | relative_url }}#http-request-lifecycle) và [ER diagram]({{ '/developer/architecture/module-ownership.html' | relative_url }}).

## Planned Architecture

```mermaid
stateDiagram-v2
    [*] --> IN_PROGRESS : start hoạt động
    IN_PROGRESS --> SUBMITTED : submit dự kiến
    SUBMITTED --> COMPLETED : hoàn tất chấm dự kiến
    IN_PROGRESS --> EXPIRED : xử lý hết hạn dự kiến
    IN_PROGRESS --> CANCELLED : hủy dự kiến
```

Chỉ bước tạo `IN_PROGRESS` có REST operation hiện tại. Các cạnh còn lại minh họa trạng thái trong enum/schema cho phạm vi **Planned**, không phải workflow đã được chốt. `attempt_items`, `exercise_responses`, `grading_runs` và `attempt_topic_results` đã có DDL. Việc tạo snapshot, autosave, submit, grading/regrade, lấy result, xuất event điểm, progress projection và auto-submit còn thiếu application workflow. `deadlineAt` hiện được lưu trong attempt và chưa kích hoạt job.

## NIT-174 và NIT-185

- **NIT-174.** Kế hoạch trong `plans/identity-access-completion-plan.md` ghi nhận owner isolation. Checkout có `PracticeAttemptAccessPolicy` và test truy cập sai chủ sở hữu. UUID người dùng lấy từ principal đã resolve.
- **NIT-185.** Repo không có đặc tả hoặc commit gắn ID này để xác định scope/acceptance criteria. Bằng chứng hiện có giới hạn ở ba operation trên, các enum và schema practice. Không thể kết luận task đã hoàn tất từ dữ liệu repo.

| Test | Phạm vi thể hiện trong source |
|---|---|
| `PracticeAttemptServiceTest` | Idempotency, attempt đang mở, attempt number, quyền đọc qua policy. |
| `PracticeAttemptWebIntegrationTest` | Boot/MockMvc và PostgreSQL cho API, validation, principal và 404 sai owner. |
| `AccessTokenTest`, `EndpointAuthorizationTest`, `AccountReplicaTest` | Token, caller matrix, projection. |
| `JsonSchemaContractTest` | Fixture response payload với JSON Schema. Các test này không chứng minh endpoint submit đã tồn tại. |
| `DatabaseRoleTest`, `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest`, `ModularityTest`, `PracticeArchitectureTest` | Isolation, migration, schema ownership và module boundary. |
