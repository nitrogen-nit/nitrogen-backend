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

| Service | Database (local) | Module | Schema | Bảng |
|---|---|---|---|---|
| `learner` | `learner_db` | `identity` | `identity` | `users`, `user_roles`, `oauth_accounts`, `refresh_tokens`, `password_reset_tokens`, `email_verification_tokens`, `keycloak_sync`, `admin_lease` |
| | | `administration` | `administration` | `audit_logs`, `security_events` |
| | | `progress` | `progress` | Chỉ có schema, không có bảng |
| | | `flashcard` | `flashcard` | Chỉ có schema, không có bảng |
| `authoring` | `authoring_db` | `curriculum` | `curriculum` | `curricula`, `curriculum_nodes` |
| | | `chemistry` | `chemistry` | Chỉ có schema, không có bảng |
| | | `content` | `content` | Chỉ có schema, không có bảng |
| | | `assessment` | `assessment` | Chỉ có schema, không có bảng |
| | | `examination` | `examination` | Chỉ có schema, không có bảng |
| | | `simulation` | `simulation` | Chỉ có schema, không có bảng |
| | | `replica` | `replica` | `known_users` |
| `delivery` | `delivery_db` | `practice` | `practice` | `practice_attempts`, `attempt_items`, `exercise_responses`, `grading_runs`, `attempt_topic_results` |
| | | `replica` | `replica` | `known_users` |
| `notification` | `notification_db` | `email` | `email` | Chỉ có schema, không có bảng |
| | | `replica` | `replica` | `known_users` |
| mọi service | database của chính nó | `integration` | `integration` | `outbox_events`, `processed_messages` (mỗi database một bộ) |

Ánh xạ này nằm trong `NitrogenModules.SERVICE_MODULES` (`libs/nitrogen-test-support`).

Module `curriculum` tổ chức cây theo thứ tự `GRADE → CHAPTER → LESSON → TOPIC`. `CurriculumNodeService` kiểm tra loại node cha khi thêm hoặc di chuyển node, và chỉ cho di chuyển trong cùng chương trình học và khối lớp.

## Đóng gói bên trong service

Mỗi module sở hữu các package domain, repository, service và web của mình. Chỉ `api`, `dto` và `events` (nếu có) công khai cho module khác. Khai báo phụ thuộc trong `package-info.java` và kiểm tra bằng `ApplicationModules`/ArchUnit. Module kỹ thuật `common` và `platform` vẫn mở, nhưng không mở database của service khác. Đây là các quy tắc còn giữ lại từ ADR một-ứng-dụng đã gỡ.

## Quyền sở hữu migration

- Migration của service nằm ở `services/<service>/src/main/resources/db/migration/<module>/`.
- Migration của `integration` nằm ở `libs/nitrogen-platform/src/main/resources/db/migration/integration/` và chạy trong mọi database của service.
- Migration của `replica` nằm ở `libs/nitrogen-account-replica/src/main/resources/db/migration/replica/` và chạy trong database của authoring, delivery, notification.
- Tên file theo dạng `V<timestamp>__<module>_<description>.sql`.
- Version là duy nhất trong toàn bộ repository.
- Migration chỉ ghi vào schema của module sở hữu.
- Migration không bao giờ tham chiếu schema của service khác: schema đó nằm ở database khác.
- Tham chiếu giữa các schema trong cùng service chỉ được phép khi đã review và được liệt kê trong `FlywayMigrationOwnershipTest` của service. Không có tham chiếu nào được duyệt.

Tham chiếu giữa service không được dùng khoá ngoại hay join database; association đối tượng JPA giữa module cũng bị cấm. Tham chiếu giữa service là cột `UUID` trần, đánh dấu trong Java bằng `@ModuleReference("<module>")`.

| Bên sở hữu | Tham chiếu logic | Cách giữ nhất quán |
|---|---|---|
| `practice.practice_attempts.user_id` | `identity.users(id)` | UUID đọc qua `AuthenticatedUser`, do `AccountResolver` ánh xạ từ `(iss, sub)` của token; không có khoá ngoại |
| `replica.known_users.user_id` | `identity.users(id)` | Event `core.User*`, tra cứu và backfill qua API nội bộ của learner; so theo `source_version` |

## Phụ thuộc giữa module

Khai báo trong `package-info.java` của từng module (`@ApplicationModule(allowedDependencies = ...)`) và được `ModularityTest` của từng service kiểm tra:

| Module | Phụ thuộc được phép |
|---|---|
| `identity` | `common`, `platform`, `administration::api`, `administration::dto`, `integration::api`, `integration::dto` |
| Mọi module nghiệp vụ khác | `common`, `platform` |

Một module chỉ được phụ thuộc vào module trong cùng service (cộng với `integration`, module mà service nào cũng có). `common` và `platform` là module mở từ thư viện dùng chung: shared kernel và hạ tầng kỹ thuật (security, messaging, outbox publisher, observability, scheduling).

## Authoring và Notification

| Module | Thiết kế nội bộ và kiểm thử |
|---|---|
| `authoring/curriculum` | Package `vn.nitrogen.curriculum` có `domain`, `repository` và `service`. `Curriculum` giữ code, name, trạng thái `DRAFT/PUBLISHED`. `CurriculumNode` giữ UUID curriculum và parent. `CurriculumNodeService.addChild` kiểm loại cha rồi gọi factory `CurriculumNode.child`. `move` kiểm cha, loại, curriculum và grade trước `moveTo` và `saveAndFlush`. Các repository mở truy vấn JPA theo code hoặc curriculum. Test tiêu biểu gồm `CurriculumRepositoryTest`, `CurriculumNodeServiceIntegrationTest`, `CurriculumOptimisticLockTest` và `CurriculumUpgradeMigrationTest`. |
| `authoring/chemistry`, `content`, `assessment`, `examination`, `simulation` | Mỗi package có module declaration và schema migration riêng. Phần nghiệp vụ, HTTP, DTO/mapper và persistence table thuộc phạm vi **Planned**. Các test kiến trúc kiểm dependency và quyền sở hữu schema. |
| `notification/email` | `vn.nitrogen.email` khai báo module và Flyway tạo schema `email`. Delivery mail, controller, service, DTO/mapper, model và repository thuộc phạm vi **Planned**. Các test service hiện kiểm bootstrap, schema, database role, account replica và endpoint authorization harness. |
| `authoring/replica`, `delivery/replica`, `notification/replica` | `vn.nitrogen.replica` đến từ `nitrogen-account-replica`. Dùng JDBC, record `KnownUser`, mapper ở `UserEventParser` và `LearnerAccountClient.AccountState.toKnownUser`, cấu hình ở `ReplicaConfig` và `nitrogen-account-replica.yml`. Test chính nằm ở thư viện và các `AccountReplicaTest` của service. Xem [account projection]({{ '/developer/architecture/messaging.html' | relative_url }}#account-projection). |

Curriculum có application service với profile `core` và transaction ghi cho hai thao tác. REST controller, DTO, mapper, authorization theo bản ghi và OpenAPI curriculum thuộc phạm vi **Planned**. Cấu hình runtime hiện là `services/authoring/src/main/resources/application.yml` và security chung từ platform. Notification import cùng profile security và cấu hình replica. Actuator và springdoc có thể phục vụ hạ tầng HTTP dù hai service chưa có route nghiệp vụ. Account listener của Notification là consumer của module `replica`.

```mermaid
flowchart LR
    subgraph A["Authoring · curriculum"]
        S["CurriculumNodeService · core"]
        R["CurriculumNodeRepository"]
        C["CurriculumRepository"]
        D["Curriculum / CurriculumNode"]
        S --> R --> D
        C --> D
    end
    D --> DB[("authoring_db · curriculum")]
    subgraph N["Notification · replica"]
        U["UserEventListener"]
        KS["KnownUserService"]
        U --> KS
    end
    MQ["RabbitMQ"] --> U
    KS --> ND[("notification_db · replica")]
```

```mermaid
classDiagram
    class Curriculum {
        +rename(name)
        +publish()
    }
    class CurriculumNode {
        +root(curriculumId, code, title, grade, sortOrder)
        +child(parent, nodeType, code, title, sortOrder)
        +moveTo(newParent, newSortOrder)
    }
    class CurriculumNodeType {
        +canContain(child)
    }
    class CurriculumNodeService {
        +addChild(parentId, nodeType, code, title, sortOrder)
        +move(nodeId, newParentId, newSortOrder)
    }
    CurriculumNodeService --> CurriculumNodeRepository
    CurriculumNodeRepository --> CurriculumNode
    CurriculumRepository --> Curriculum
    CurriculumNode --> CurriculumNodeType
    CurriculumNode ..> Curriculum : curriculumId
    CurriculumNode ..> CurriculumNode : parentId
```

Nguồn trong `services/authoring/src/main/java/vn/nitrogen/curriculum/` và migration `V202612221400__curriculum_create_tables.sql`. UUID tách object graph JPA khỏi cây. FK composite ngăn parent khác curriculum, còn loại node và grade được kiểm tại application service. SQL không tự kiểm chu trình dài hay quy tắc chuyển cấp. Các thao tác qua `CurriculumNodeService` dùng phân cấp có thứ tự để giữ cấu trúc hợp lệ.

## Database design

Migration mô-đun ở `services/<service>/src/main/resources/db/migration/`, kèm migration thư viện được import từ classpath. Diagram dưới đây dùng các cạnh liền để chỉ FK vật lý. Entity đứng riêng là bảng độc lập trong cùng database. Mỗi database có Flyway history riêng trong `flyway_history`. `FlywayMigrationOwnershipTest`, `DatabaseRoleTest` và `MigrateFromEmptyDbTest` kiểm schema, role và khởi tạo từ database rỗng.

### learner_db

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : assigns
    USERS ||--o{ OAUTH_ACCOUNTS : links
    USERS ||--o{ EMAIL_VERIFICATION_TOKENS : issues
    USERS ||--o{ REFRESH_TOKENS : owns
    USERS ||--o{ PASSWORD_RESET_TOKENS : owns
    USERS ||--o| KEYCLOAK_SYNC : queues
    USERS {
        uuid id PK
        string email
        string status
        bigint row_version
        timestamp created_at
        timestamp updated_at
    }
    USER_ROLES {
        uuid user_id PK,FK
        string role PK
        timestamp assigned_at
    }
    OAUTH_ACCOUNTS {
        uuid id PK
        uuid user_id FK
        string issuer
        string provider_subject
        bigint row_version
    }
    EMAIL_VERIFICATION_TOKENS {
        uuid id PK
        uuid user_id FK
        string token_hash UK
    }
    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        string token_hash UK
    }
    PASSWORD_RESET_TOKENS {
        uuid id PK
        uuid user_id FK
        string token_hash UK
    }
    KEYCLOAK_SYNC {
        uuid user_id PK,FK
        string status
        bigint revision
        int attempts
        timestamp next_attempt_at
        timestamp leased_until
        timestamp requested_at
        timestamp updated_at
    }
    AUDIT_LOGS {
        uuid id PK
        uuid actor_id
        uuid target_id
        timestamp occurred_at
    }
    SECURITY_EVENTS {
        uuid id PK
        uuid actor_id
        string event_type
        timestamp occurred_at
    }
    OUTBOX_EVENTS {
        uuid id PK
    }
    PROCESSED_MESSAGES {
        string consumer_name PK
        uuid message_id PK
    }
```

- `identity.users` có unique index `uk_users_email` trên `lower(email)`. `User` quản lý `created_at`, `updated_at`, `email_verified_at`, `last_login_at` và `@Version row_version`. `identity.user_roles` có PK composite và index theo `role`. `assigned_at` có default từ SQL. Bảng role còn trong migration, nhưng entity `User` hiện lấy role runtime từ Keycloak qua lớp xác thực/DTO.
- `identity.oauth_accounts` giữ `provider`, email phía provider, `linked_at`, `updated_at` và `@Version`. FK `user_id` có index. Bộ migration issuer làm `issuer` NOT NULL và giữ uniqueness theo `(issuer, provider_subject)`; constraint cũ theo provider được thay thế.
- Ba bảng token dùng FK `ON DELETE CASCADE`, unique token hash, thời điểm issue/expiry/consume hoặc revoke, partial index theo user cho token chưa dùng/chưa thu hồi và `row_version`. `AbstractUserToken` khai báo `@Version`. Native email verification có runtime. Refresh/password reset đi qua Keycloak.
- `identity.keycloak_sync` dùng `user_id` vừa PK vừa FK `ON DELETE CASCADE`. `revision` là counter công việc, tách với `User.row_version`. Partial index `ix_keycloak_sync_pending` theo `next_attempt_at` cho job quét `PENDING`. `KeycloakSyncRepository.claim` dùng `FOR UPDATE SKIP LOCKED` và lease. Nguồn là `V202612250001__identity_keycloak_sync.sql`.
- `administration.audit_logs` và `security_events` có PK UUID, `occurred_at` và `correlation_id`. Các index theo actor/time, target/time (audit), type/time và IP/time (security) hỗ trợ tra cứu. `actor_id`, `target_id` là tham chiếu audit logic. Lịch sử log là bản ghi append qua service.
- `progress` và `flashcard` có schema. Các migration gốc của `identity` và `administration` thể hiện DDL theo từng bước trên database greenfield.

### authoring_db

```mermaid
erDiagram
    CURRICULA ||--o{ CURRICULUM_NODES : contains
    CURRICULUM_NODES o|--o{ CURRICULUM_NODES : parent
    CURRICULA {
        uuid id PK
        string code UK
        string status
        bigint row_version
    }
    CURRICULUM_NODES {
        uuid id PK
        uuid curriculum_id FK
        uuid parent_id FK
        string code UK
        string node_type
        int grade
        int sort_order
        bigint row_version
    }
    KNOWN_USERS {
        string issuer PK
        string subject PK
        uuid user_id
        bigint source_version
    }
    OUTBOX_EVENTS {
        uuid id PK
    }
    PROCESSED_MESSAGES {
        string consumer_name PK
        uuid message_id PK
    }
```

- `curricula` và `curriculum_nodes` có code unique toàn bảng, cột audit `created_at`/`updated_at` và `@Version row_version`. Các entity tự đặt thời gian bằng callback JPA.
- Node có unique `(curriculum_id,id)` làm đích cho FK cha `(curriculum_id,parent_id)`. FK tới curriculum và parent dùng `ON DELETE RESTRICT`. Unique `(curriculum_id,parent_id,sort_order)` dùng `NULLS NOT DISTINCT DEFERRABLE INITIALLY IMMEDIATE` để tính cả node gốc và hỗ trợ sắp thứ tự trong transaction có defer constraint.
- Các check còn lại bảo vệ loại, độ dài/định dạng code qua kiểu và regex, root là GRADE, tránh tự trỏ, grade 1–12 và sort order dương. `chemistry`, `content`, `assessment`, `examination`, `simulation` chỉ có schema.

### delivery_db

```mermaid
erDiagram
    PRACTICE_ATTEMPTS ||--o{ ATTEMPT_ITEMS : contains
    ATTEMPT_ITEMS ||--o| EXERCISE_RESPONSES : has
    PRACTICE_ATTEMPTS ||--o{ GRADING_RUNS : grades
    GRADING_RUNS o|--o{ GRADING_RUNS : supersedes
    GRADING_RUNS ||--o{ ATTEMPT_TOPIC_RESULTS : produces
    PRACTICE_ATTEMPTS {
        uuid id PK
        uuid user_id
        uuid origin_id
        int attempt_no
        bigint row_version
    }
    ATTEMPT_ITEMS {
        uuid id PK
        uuid attempt_id FK
        uuid exercise_version_id
        bigint row_version
    }
    EXERCISE_RESPONSES {
        uuid attempt_item_id PK,FK
        jsonb raw_response
        bigint row_version
    }
    GRADING_RUNS {
        uuid id PK
        uuid attempt_id FK
        uuid supersedes_run_id FK
        int run_number
    }
    ATTEMPT_TOPIC_RESULTS {
        uuid attempt_id PK,FK
        uuid topic_node_id PK
        uuid grading_run_id PK,FK
    }
    KNOWN_USERS {
        string issuer PK
        string subject PK
        uuid user_id
        bigint source_version
    }
    OUTBOX_EVENTS {
        uuid id PK
    }
    PROCESSED_MESSAGES {
        string consumer_name PK
        uuid message_id PK
    }
```

- `practice_attempts` dùng `@Version`, `started_at`, `updated_at`, hạn và thời điểm submit/complete. Unique cho `(user_id,origin_type,origin_id,attempt_no)`, một attempt active trên mỗi origin, `(user_id,idempotency_key)` nếu có key và `resume_key_hash` nếu có. Index phục vụ lịch sử theo user và các predicate deadline/chờ grading trong schema.
- `attempt_items` FK đến attempt, unique `(attempt_id,display_order)`, có `graded_at` và `row_version`. `exercise_responses` dùng PK đồng thời là FK item, JSONB, `answered_at`, `updated_at`, `last_client_request_id` và `row_version`. Những cột version ở hai bảng này hiện nằm ở DDL.
- `grading_runs` lưu snapshot chấm, `started_at`/`completed_at`, unique attempt/run number, partial unique external request và self FK cho run bị thay. `attempt_topic_results` có PK ba cột. FK composite `(grading_run_id,attempt_id)` tới cặp `(id,attempt_id)` bảo vệ dữ liệu theo đúng attempt. FK practice hiện đều `ON DELETE RESTRICT`.
- `user_id` là UUID learner. Origin, topic và version ID mang quan hệ logic với dữ liệu authoring theo loại. Table cho item/response/result tách riêng khỏi runtime đang có của `PracticeAttempt`. Nguồn DDL chính là `V202608301000__practice_attempt_runtime.sql`.

### notification_db

```mermaid
erDiagram
    KNOWN_USERS {
        string issuer PK
        string subject PK
        uuid user_id
        string status
        bigint source_version
        timestamp verified_at
        timestamp updated_at
    }
    OUTBOX_EVENTS {
        uuid id PK
        string routing_key
        string status
    }
    PROCESSED_MESSAGES {
        string consumer_name PK
        uuid message_id PK
        timestamp processed_at
    }
```

`email` được tạo bởi `V202612100900__email_create_schema.sql`. Bảng `replica.known_users` là dữ liệu runtime được worker cập nhật, và `integration` là hạ tầng cục bộ. Ba bảng trong diagram độc lập về FK. Consumer transaction liên kết dedup marker với ghi replica bằng commit chung.

### Schema dùng chung và locking

| Schema | Khóa, index và concurrency |
|---|---|
| `integration.outbox_events` trên cả bốn DB | UUID PK, event type/routing key, JSONB, `occurred_at`, `published_at`, `failed_at`, retry và lease. Có index `idx_outbox_publishable` và `ix_outbox_correlation_id`. `OutboxClaimRepositoryImpl.claimPending` dùng `FOR UPDATE SKIP LOCKED` trong transaction ngắn. Update sau publish ràng buộc theo `locked_by` và trạng thái. |
| `integration.processed_messages` trên cả bốn DB | PK `(consumer_name,message_id)`, `correlation_id`, index `processed_at`. Insert conflict do repository xử lý trước khi apply handler. |
| `replica.known_users` trên ba DB | PK `(issuer,subject)`, `user_id` logic, `source_version` từ learner, `verified_at` và `updated_at`. SQL upsert có điều kiện theo version và freshness ngay trong một statement. |

Nguồn là `libs/nitrogen-platform/src/main/resources/db/migration/integration/` và `libs/nitrogen-account-replica/src/main/resources/db/migration/replica/V202612240900__replica_known_users.sql`. Các runtime entity có `@Version` dùng optimistic locking. `AdminLeaseRepository` tuần tự hóa mutation admin trên toàn bộ replica learner bằng lease trong `identity.admin_lease`, không giữ transaction khi gọi Keycloak. Không thấy query SQL xuyên database, cấu hình multi-datasource hoặc FK vật lý nối các service trong migrations đã rà soát. Các read HTTP về account dùng API nội bộ, theo [ADR 0002]({{ '/developer/decisions/0002-cross-module-references.html' | relative_url }}) và [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }}).
