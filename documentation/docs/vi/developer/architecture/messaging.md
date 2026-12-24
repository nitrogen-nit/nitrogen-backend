---
permalink: /developer/architecture/messaging.html
layout: default
title: "Messaging, outbox và consumer idempotent"
lang: vi
ref: developer/architecture/messaging
---

# Messaging, outbox và consumer idempotent

Các service dùng cùng thư viện platform và giữ `integration.outbox_events`, `integration.processed_messages` trong database riêng. Profile `web` chạy publisher. Profile `worker` chạy account listener ở authoring, delivery và notification. [ADR 0003]({{ '/developer/decisions/0003-transaction-and-outbox-boundaries.html' | relative_url }}) quy định ranh giới transaction.

## Từ transaction nghiệp vụ đến consumer

```mermaid
sequenceDiagram
    participant S as ProfileBootstrapService
    participant L as learner_db
    participant P as OutboxPublisher
    participant Q as RabbitMQ
    participant C as UserEventListener
    participant PS as ProcessedMessageService
    participant D as DB của consumer
    S->>L: BEGIN · user + OAuth link + audit
    S->>L: OutboxApi.append trong cùng transaction
    S->>L: COMMIT
    P->>L: OutboxService.claimPending · SKIP LOCKED
    L-->>P: Batch đã giữ lease · COMMIT
    P->>Q: convertAndSend ngoài transaction
    Q-->>P: Publisher confirm
    P->>L: markPublished nếu ACK và không return
    Q->>C: Deliver từ known-users.v1
    C->>PS: RabbitIdempotentConsumer · validate envelope
    PS->>D: BEGIN · kiểm INSERT processed_messages
    alt Message mới
        PS->>D: KnownUserService.apply · upsert theo version
    else Trùng messageId của cùng consumer
        Note over PS,D: Bỏ qua handler
    end
    PS->>D: COMMIT
    C-->>Q: basicAck sau khi transaction trả về
```

Broker confirm và consumer ACK độc lập. Có thể consumer đã nhận event trước khi publisher cập nhật `PUBLISHED`. Producer commit trạng thái nghiệp vụ cùng outbox qua `OutboxService.append` (`MANDATORY`). PostgreSQL lưu trạng thái, còn `OutboxPublisher.publishPendingBatch` đọc và gửi message qua AMQP. `ProcessedMessageService.process` dùng transaction rollback cả marker lẫn side effect nếu handler lỗi. `RabbitIdempotentConsumer.processAndAcknowledge` ACK sau khi transaction thành công. Dedup độc lập theo `(consumer_name, message_id)`.

## Topology RabbitMQ

| Thành phần | Tên và hành vi |
|---|---|
| Exchange chính | `nitrogen.events.v1`, durable topic. Routing key lấy từ dòng outbox. |
| Queue account của từng service | `<service>.known-users.v1`, durable quorum, bind đúng `core.user.provisioned` và `core.user.status-changed`. |
| Retry account riêng | `<service>.known-users.retry.v1`, quorum, TTL 30 giây. Main queue dead-letter qua default exchange tới retry queue. Hết TTL thì quay lại đúng main queue qua default exchange. |
| Retry hạ tầng dùng chung | `nitrogen.retry.v1` → `nitrogen.retry.30s.v1` (bind `#`), TTL 30 giây rồi dead-letter về event exchange. Account worker dùng retry riêng để tránh phát lại cho các service khác. |
| DLQ dùng chung | `nitrogen.dead-letter.v1` → `nitrogen.events.dlq.v1`, quorum, bind `#`. |

Xem `RabbitTopologyConfig`, `MessagingTopology` và `ReplicaTopologyConfig.replicaTopology`. Queue account được khai báo ở cả web và worker. `UserEventListener.configureRabbitListeners` đăng ký `SimpleRabbitListenerEndpoint` với manual ACK ở worker. Việc tự đổi JSON trong `onMessage` giúp listener xử lý lỗi conversion cùng các nhánh DLQ.

```mermaid
flowchart TD
    M["UserEventListener.onMessage"] --> V{"Đọc envelope và xử lý thành công?"}
    V -->|Thành công hoặc duplicate| A["ACK"]
    V -->|Envelope / version / conversion lỗi| Q["Gửi DLQ kèm failed consumer"]
    V -->|Lỗi khác| R{"x-death rejected ≥ 5?"}
    R -->|Chưa| J["basicReject không requeue"]
    J --> T["Retry queue riêng · TTL 30 giây"]
    T --> M
    R -->|Đủ| Q
    Q --> Z["ACK bản gốc sau khi gọi send"]
```

Lỗi parse/contract do `MessageEnvelopeValidator` hoặc `UserEventParser` phát hiện vào nhánh DLQ. Lỗi xử lý khác dùng `x-death` reason `rejected` của đúng queue để giới hạn năm lần retry. `deadLetter` lấy routing key gốc, gắn `x-nitrogen-failed-consumer` rồi gọi `RabbitTemplate.send` trước `basicAck`. Nhánh này không chờ broker confirm tường minh. Xem [đánh giá kiến trúc]({{ '/developer/architecture/overview.html' | relative_url }}).

## Envelope và event catalog

`MessageEnvelope` gồm `messageId` (UUID của outbox), `messageType`, `schemaVersion`, `correlationId`, `causationId` tùy chọn, `aggregateType`, `aggregateId`, `occurredAt` và JSON object `payload`. `occurredAt` phản ánh thời điểm tạo event trước publish. `schemaVersion` là phiên bản contract, tách biệt với `payload.version` là phiên bản hồ sơ. Runtime validate envelope và parse payload theo type/version. JSON Schema trong `contracts/json-schema/messages/` giữ contract cho fixture và tích hợp.

| Message type / routing key | Producer | Payload v1 chính | Consumer thực tế / trạng thái |
|---|---|---|---|
| `identity.UserRegistered` / `identity.user.registered` | `UserRegistrationService.appendEvents` | `userId`, `registeredAt`, `emailVerified` | Producer **Implemented**. Chưa có binding nghiệp vụ. |
| `identity.EmailVerificationRequested` / `identity.email-verification.requested` | `UserRegistrationService.appendEvents`, causation trỏ event registered | `userId`, `email`, `displayName`, `verificationToken`, `expiresAt` | Producer **Implemented**. Consumer gửi mail **Planned**. |
| `core.UserProvisioned` / `core.user.provisioned` | `ProfileBootstrapService.provision` → `IdentityEventPublisher.userProvisioned` | `userId`, `issuer`, `subject`, `status`, `version`, `provisionedAt` | **Implemented** trên authoring, delivery và notification. |
| `core.UserStatusChanged` / `core.user.status-changed` | `AdminUserService.changeStatus` → `IdentityEventPublisher.userStatusChanged` cho từng OAuth link Keycloak | Cùng định danh/trạng thái/version, thêm `previousStatus`, `changedAt` | **Implemented** cho lock/unlock qua learner và ba consumer. Chưa kiểm chứng end-to-end runtime của API admin trong lần rà soát. |

| Producer thực thi | Learner consumer | Authoring worker | Delivery worker | Notification worker |
|---|---|---|---|---|
| Learner · UserProvisioned v1 | | `authoring.known-users.v1` | `delivery.known-users.v1` | `notification.known-users.v1` |
| Learner · UserStatusChanged v1 khi lock/unlock đổi trạng thái | | Cùng queue | Cùng queue | Cùng queue |
| Learner · hai event đăng ký v1 | | | | |

Hai event đăng ký được ghi outbox dù chưa có consumer. Với topology hiện tại, publish mandatory không có route sẽ được return. Message core không chứa email/token. Fixture đầy đủ envelope cho core nằm ở `contracts/fixtures/messages/`. `UserEventParser` đọc tập con field và chấp nhận field lạ; các schema v1 hiện đặt `additionalProperties: false`. Cần thống nhất chính sách version trước khi thêm field vào contract đã phát hành. Xem changelog tại `contracts/CHANGELOG.md`.

## Outbox publisher và retry

```mermaid
stateDiagram-v2
    [*] --> PENDING : commit outbox
    PENDING --> PENDING : claim lease hoặc retry còn lượt
    PENDING --> PUBLISHED : broker ACK và không return
    PENDING --> FAILED : hết ngưỡng lỗi publish
    PUBLISHED --> [*]
    FAILED --> [*]
```

`OutboxClaimRepositoryImpl` claim batch bằng `FOR UPDATE SKIP LOCKED`, ghi `locked_by` và `locked_until`, rồi release DB lock lúc commit. `OutboxPublisher` chờ correlated confirm cho từng event. Nếu nack, broker return, timeout, interrupt hoặc exception, `recordFailure` gọi `OutboxService.reschedule` hoặc `markFailed`. Code tương ứng là `RABBIT_CONFIRM_NACK`, `RABBIT_MESSAGE_RETURNED`, `RABBIT_CONFIRM_TIMEOUT`, `RABBIT_PUBLISH_INTERRUPTED`, `RABBIT_PUBLISH_ERROR`. Replica chết giữa publish và cập nhật row có thể dẫn tới phát lại sau khi lease hết hạn. `OutboxApi.findFailed` là facade đọc các dòng lỗi. `processed_messages` có index theo thời gian và chưa có job tự dọn.

### Cấu hình

| Property | Biến môi trường | Mặc định |
|---|---|---|
| `nitrogen.outbox.publish-interval` | `NITROGEN_OUTBOX_PUBLISH_INTERVAL` | `PT5S` |
| `nitrogen.outbox.batch-size` | `NITROGEN_OUTBOX_BATCH_SIZE` | `100` |
| `nitrogen.outbox.lease-duration` | `NITROGEN_OUTBOX_LEASE_DURATION` | `PT30S` |
| `nitrogen.outbox.confirm-timeout` | `NITROGEN_OUTBOX_CONFIRM_TIMEOUT` | `PT10S` |
| `nitrogen.outbox.max-retries` | `NITROGEN_OUTBOX_MAX_RETRIES` | `8` |
| `nitrogen.outbox.retry-base-delay` | `NITROGEN_OUTBOX_RETRY_BASE_DELAY` | `PT5S` |
| `nitrogen.outbox.retry-max-delay` | `NITROGEN_OUTBOX_RETRY_MAX_DELAY` | `PT15M` |
| `nitrogen.outbox.worker-id` | — | `${HOSTNAME}-<uuid>` |

Backoff: lần retry thứ *n* chờ `retry-base-delay × 2^(n-1)`, không vượt `retry-max-delay` (mặc định 5s, 10s, 20s, … tối đa 15 phút).

## Account projection {#account-projection}

NIT-162 có implementation ở **authoring, delivery và notification** qua thư viện `nitrogen-account-replica`. Learner sở hữu trạng thái gốc qua `LearnerAccountResolver`. Mỗi service replica có DB, queue và confidential client riêng.

| Thành phần | Trách nhiệm trong `libs/nitrogen-account-replica/src/main/java/vn/nitrogen/replica/` |
|---|---|
| `domain/KnownUser` | Record chứa issuer, subject, business UUID, status, source version, verified time. Chỉ `ACTIVE` được coi là hoạt động. |
| `repository/KnownUserRepository` | JDBC `find` và `upsertIfNewer` vào `replica.known_users` theo khóa `(issuer,subject)`. |
| `service/KnownUserService` | `find` read-only, `apply` cho event, `applyAndGet` cho lookup, `applyAll` cho page. Ghi và đọc lại sau lookup để nhận trạng thái mới hơn nếu event vừa cập nhật. |
| `service/KnownUserAccountResolver` | Chuyển cache hit còn mới thành Active/Inactive, fallback HTTP khi miss/stale, đóng quyền nếu nguồn gốc lỗi. |
| `service/LearnerAccountClient` | `RestClient` gọi lookup/page. `ServiceTokenInterceptor` của platform dùng Spring OAuth2 Client Credentials và lưu authorized client theo process. Timeout kết nối mặc định 1 giây, đọc 2 giây. |
| `service/KnownUserBackfill` | `runWhenDue` kích hoạt `run` ở web. Tra trang 500 theo cursor API, transaction ghi theo page. |
| `messaging/UserEventListener` và `UserEventParser` | Nhận, dedup, parse và gọi `KnownUserService.apply` trong transaction đích. |

```mermaid
classDiagram
    class KnownUserAccountResolver {
        +resolve(jwt)
    }
    class KnownUserService {
        +find(issuer, subject)
        +apply(user)
        +applyAndGet(user)
        +applyAll(page)
    }
    class KnownUserRepository {
        +find(issuer, subject)
        +upsertIfNewer(user)
    }
    class LearnerAccountClient {
        +lookup(issuer, subject)
        +page(after, limit)
    }
    KnownUserAccountResolver ..|> AccountResolver
    KnownUserAccountResolver --> KnownUserService
    KnownUserAccountResolver --> LearnerAccountClient
    KnownUserBackfill --> KnownUserService
    KnownUserBackfill --> LearnerAccountClient
    UserEventListener --> UserEventParser
    UserEventListener --> KnownUserService
    KnownUserService --> KnownUserRepository
    KnownUserRepository --> KnownUser
```

`upsertIfNewer` ghi khi `source_version` tăng hoặc khi bằng version nhưng `verified_at` mới hơn. Dùng `GREATEST` để thời điểm xác minh không lùi. Timestamp event được giới hạn bằng `min(occurredAt, now)`. HTTP client dùng thời điểm bắt đầu lần đọc. MessageId trùng được chặn trước handler. Event khác messageId nhưng version cũ không ghi đè. Giới hạn freshness mặc định `PT4M`, cấu hình dương tối đa `PT5M`. Khi quá giới hạn, service yêu cầu trạng thái mới trước khi cấp quyền bằng entry active.

### User Provisioned Event

```mermaid
sequenceDiagram
    participant P as ProfileBootstrapService
    participant L as learner_db
    participant O as OutboxPublisher
    participant M as RabbitMQ
    participant U as UserEventListener
    participant R as KnownUserRepository
    P->>L: Commit profile và core.UserProvisioned
    O->>L: Claim event
    O->>M: Publish core.user.provisioned
    M->>U: Deliver đến từng queue riêng
    U->>R: Upsert cùng transaction dedup
    U-->>M: ACK sau commit
```

### User Status Changed Event

```mermaid
sequenceDiagram
    participant A as AdminUserService
    participant P as IdentityEventPublisher
    participant L as learner_db
    participant O as OutboxPublisher
    participant M as RabbitMQ
    participant U as UserEventListener
    participant R as KnownUserRepository
    A->>L: Lock/unlock · saveAndFlush thu row_version mới
    A->>P: userStatusChanged cho từng link
    P->>L: Append outbox cùng transaction
    A->>L: Commit status, audit, outbox và yêu cầu Keycloak sync
    O->>L: Claim event
    O->>M: Publish core.user.status-changed
    M->>U: Deliver vào queue của từng service
    U->>R: Apply khi version hoặc freshness cho phép
    U-->>M: ACK sau commit
```

### Account Resolution

```mermaid
sequenceDiagram
    participant C as NitrogenJwtAuthenticationConverter
    participant A as KnownUserAccountResolver
    participant S as KnownUserService
    C->>A: resolve(jwt)
    A->>S: find(iss, sub)
    S-->>A: KnownUser còn mới
    alt ACTIVE
        A-->>C: Active(userId)
    else Trạng thái khác
        A-->>C: Inactive
    end
```

### Backfill

```mermaid
sequenceDiagram
    participant B as KnownUserBackfill
    participant C as LearnerAccountClient
    participant L as AccountStateService
    participant S as KnownUserService
    loop Mỗi page cho tới nextCursor null
        B->>C: page(after, 500)
        C->>L: GET /internal/v1/accounts
        L-->>C: AccountStatePage
        C-->>B: items + nextCursor
        B->>S: applyAll trong transaction của page
    end
```

Scheduler bắt đầu kiểm tra sau 10 giây và tick với fixed delay một phút. Sau một lượt thành công, lần tiếp theo được phép sau `PT6H` theo mặc định. `LearnerUnavailableException` để lần tick sau chạy lại từ đầu. Keyset cursor là `oauth_accounts.id`. API mặc định 500, clamp `1..1000`. Mỗi HTTP page thực hiện ngoài transaction ghi replica.

### Projection Cache Miss

```mermaid
sequenceDiagram
    participant A as KnownUserAccountResolver
    participant C as LearnerAccountClient
    participant L as InternalAccountController
    participant S as KnownUserService
    Note over A: find không thấy entry
    A->>C: lookup(issuer, subject)
    C->>L: GET /internal/v1/accounts/lookup
    alt Có tài khoản
        L-->>C: AccountState
        C-->>A: KnownUser
        A->>S: applyAndGet
        S-->>A: Trạng thái cuối
    else Không có liên kết
        L-->>C: 404 ACCOUNT_NOT_FOUND
        C-->>A: Optional.empty
        Note over A: Unknown · không ghi negative entry
    end
```

### Stale Projection

```mermaid
sequenceDiagram
    participant A as KnownUserAccountResolver
    participant C as LearnerAccountClient
    participant S as KnownUserService
    S-->>A: Entry quá maxStaleness
    A->>C: lookup ngoài transaction đọc replica
    C-->>A: Trạng thái đã xác minh
    A->>S: applyAndGet
    S-->>A: Entry mới nhất sau upsert
    Note over A: Phân quyền dựa trên entry trả về
```

### Learner Service Unavailable

```mermaid
sequenceDiagram
    participant A as KnownUserAccountResolver
    participant C as LearnerAccountClient
    participant J as NitrogenJwtAuthenticationConverter
    participant E as ProblemAuthenticationEntryPoint
    A->>C: lookup
    C-->>A: LearnerUnavailableException
    alt Entry cũ đã ghi nhận inactive
        A-->>J: Inactive
        J->>E: InvalidBearerTokenException
        E-->>J: 401
    else Entry thiếu hoặc ACTIVE quá hạn
        A-->>J: Unavailable
        J->>E: AccountResolutionUnavailableException
        E-->>J: 503
    end
```

Lookup chỉ diễn giải 404 có mã `ACCOUNT_NOT_FOUND` là danh tính chưa liên kết. Timeout, token dependency lỗi hoặc 404 khác được coi là không xác minh được. Lookup 404 không ghi bản sao âm và không xóa entry đang lưu. Test trong thư viện gồm `KnownUserAccountResolverTest`, `KnownUserBackfillTest`, `LearnerAccountClientTest`, `KnownUserReplicaIntegrationTest`, `UserEventListenerIntegrationTest`. Mỗi service replica còn có `AccountReplicaTest` kế thừa harness chung.
