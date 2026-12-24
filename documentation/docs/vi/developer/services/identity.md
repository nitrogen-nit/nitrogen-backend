---
permalink: /developer/services/identity.html
layout: default
title: "Identity: tài khoản và đăng ký"
last_reviewed: 2026-12-25
lang: vi
ref: developer/services/identity
---

# Identity: tài khoản và đăng ký

Module `identity` thuộc learner, giữ tài khoản người dùng (`identity.users`) và liên kết với nhà cung cấp định danh. Đăng nhập, refresh token, đăng xuất và đặt lại mật khẩu do Keycloak đảm nhận; service khác không đọc database này mà nhận user id qua `AccountResolver` (xem [authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }})).

## Đăng ký và xác minh email

Learner cung cấp `POST /api/v1/auth/registrations` và `POST /api/v1/auth/email-verifications` cho luồng đăng ký của chính learner. Để đăng nhập qua Keycloak, tạo và xác minh người dùng trong Keycloak rồi gọi `GET /api/v1/me`.

```mermaid
sequenceDiagram
    participant C as Client
    participant R as Registration
    participant DB as learner_db
    participant V as Verification
    C->>R: email, password, displayName
    Note over R: Băm mật khẩu
    R->>DB: User PENDING, token hash, audit, outbox
    R-->>C: 202 VERIFICATION_PENDING
    C->>V: token từ email
    V->>DB: Tìm token chưa dùng, chưa hết hạn
    V->>DB: Verify email
    V-->>C: 204
```

- Email đã tồn tại vẫn nhận đúng phản hồi 202 như trên (không lộ email nào đã đăng ký), và ghi security event `REGISTRATION_DUPLICATE_EMAIL`.
- Token sai, đã dùng hoặc hết hạn đều trả `400 EMAIL_VERIFICATION_TOKEN_INVALID`.
- Chỉ lưu SHA-256 của token; token thô nằm trong event `identity.EmailVerificationRequested`. TTL: `nitrogen.identity.email-verification.ttl` (mặc định `PT24H`).
- Event được ghi vào outbox; trong `services/` không có consumer nào gửi email từ event này.

## Tạo hồ sơ từ Keycloak {#profile-bootstrap}

`GET /api/v1/me` trả hồ sơ của người gọi. Client gọi endpoint này sau khi đăng nhập, trước mọi API khác.

- Người gọi được xác định bằng cặp (`iss`, `sub`) trong token, không bằng email.
- Lần đầu cần claim `email` có giá trị và `email_verified=true`. Nếu thiếu một trong hai điều kiện, learner trả `403 EMAIL_NOT_VERIFIED`. User, liên kết `oauth_accounts`, audit và event outbox được ghi trong cùng một transaction.
- Các lần sau chỉ đọc. Request song song hoặc gửi lại nhận cùng một hồ sơ và không phát thêm event.
- Email đã thuộc tài khoản khác thì trả `409 ACCOUNT_LINK_REQUIRED`; hệ thống không tự ghép tài khoản theo email.
- Event `core.UserProvisioned` (routing key `core.user.provisioned`) theo contract `core.user-provisioned.v1`, không mang email hay token.

### Source map

| Bước | Class và method trong `services/learner/src/main/java/vn/nitrogen/identity/` |
|---|---|
| Phân giải danh tính trước REST | `service/LearnerAccountResolver.resolve` → `repository/OAuthAccountRepository.findWithUserByIssuerAndProviderSubject`. Active dùng UUID nội bộ. Danh tính mới tiếp tục với principal chưa có hồ sơ. |
| Đọc token và vào use case | `web/MeController.me` lấy `Jwt` từ credentials. `service/ProfileBootstrapService.bootstrap` dùng `Propagation.NEVER` để kiểm soát transaction bằng `TransactionTemplate`. |
| Đọc hoặc tạo | `ProfileBootstrapService.findOrProvision` gọi `find(jwt)` theo `(iss, sub)`, rồi mới kiểm claim email cho danh tính mới. Chọn display name qua `name`, `preferred_username` hoặc phần trước @, tối đa 255 ký tự. |
| Ghi | `ProfileBootstrapService.provision` gọi `User.provisioned`, `UserRepository.saveAndFlush`, `OAuthAccount.link` và `OAuthAccountRepository.saveAndFlush`. `AuditApi.record` ghi action `USER_PROVISIONED`. `IdentityEventPublisher.userProvisioned` gọi `OutboxApi.append`. |
| Trả response | `ProfileBootstrapService.toResponse` map sang `dto/MeResponse`. Danh sách role của hồ sơ và authority của request cùng lấy từ access token qua `NitrogenJwtAuthenticationConverter.roles`. |
| Đọc trạng thái cho replica | `web/InternalAccountController.lookup/page` → `service/AccountStateService.lookup/page` → `OAuthAccountRepository`. `AccountStateService.toState` đọc trạng thái và `User.getRowVersion()`. |

### Lần đăng nhập đầu và lần sau

```mermaid
sequenceDiagram
    actor C as Web client
    participant K as Keycloak
    participant R as LearnerAccountResolver
    participant M as MeController
    participant P as ProfileBootstrapService
    participant DB as learner_db
    C->>K: Authorization Code + PKCE
    K-->>C: Access token
    C->>R: GET /api/v1/me qua security chain
    R->>DB: Tra issuer và subject
    alt Đã liên kết và ACTIVE
        R->>M: NitrogenPrincipal
        M->>P: bootstrap(jwt)
        P->>DB: find(jwt) theo issuer và subject
        DB-->>P: User đã liên kết
        P-->>C: 200 MeResponse từ dữ liệu hiện tại
    else Danh tính mới
        R->>M: NitrogenUnprovisionedPrincipal
        M->>P: bootstrap(jwt)
        P->>DB: find(jwt) theo issuer và subject → rỗng
        Note over P: Kiểm email và email_verified
        P->>DB: BEGIN · kiểm email · INSERT User và OAuthAccount
        P->>DB: AuditApi.record và IdentityEventPublisher.userProvisioned
        P->>DB: COMMIT
        P-->>C: 200 MeResponse · UUID nghiệp vụ mới
    end
```

`GET /api/v1/me` có side effect ở lần đầu. Gọi lại với cùng identity đọc hồ sơ đã có. Lệnh gọi không cập nhật tự động email, display name hoặc login time của hồ sơ đã tạo.

### Provisioning đồng thời

```mermaid
sequenceDiagram
    participant A as Request A · bootstrap
    participant B as Request B · bootstrap
    participant DB as learner_db
    A->>DB: find(jwt) theo issuer và subject → rỗng
    B->>DB: find(jwt) theo issuer và subject → rỗng
    A->>DB: provision trong transaction · flush và commit
    alt B thấy email sau commit của A
        B->>DB: existsByEmailIgnoreCase rồi find lại theo issuer và subject
    else B đụng unique index lúc flush
        B->>DB: INSERT thất bại
        Note over B,DB: TransactionTemplate rollback trước khi catch
        B->>DB: find lại sau rollback
    end
    DB-->>B: Hồ sơ của transaction thắng
    Note over A,B: Cùng business UUID · một user, một link và một event
```

### Email conflict và rollback

```mermaid
sequenceDiagram
    participant M as MeController
    participant P as ProfileBootstrapService
    participant DB as learner_db
    M->>P: bootstrap(jwt)
    P->>DB: find theo issuer và subject
    alt Danh tính khác sở hữu email
        P->>DB: Kiểm email rồi tra lại identity
        DB-->>P: Không có link của caller
        P-->>M: BusinessException ACCOUNT_LINK_REQUIRED
        Note over M: GlobalExceptionHandler trả 409
    else Lỗi trong transaction lúc ghi user, link, audit hoặc outbox
        P->>DB: TransactionTemplate rollback
        alt DataIntegrityViolationException
            P->>DB: Tìm link của caller sau rollback
            DB-->>P: Hồ sơ đã commit song song hoặc rỗng
            Note over P: Trả hồ sơ nếu tìm thấy · còn lại 409
        else Database resource hoặc transaction creation unavailable
            P-->>M: SERVICE_UNAVAILABLE 503
        else Lỗi ngoài các nhánh trên
            P-->>M: Exception tới handler chung
        end
    end
```

### Hoạt động provisioning

```mermaid
flowchart TD
    T["JWT user hợp lệ qua filter"] --> X{"find có link?"}
    X -->|Có, ACTIVE| I["Đọc hồ sơ hiện có · 200"]
    X -->|Chưa có| V{"Email có giá trị và đã xác minh?"}
    V -->|Thiếu| F["EMAIL_NOT_VERIFIED · 403"]
    V -->|Đạt| E{"provision thấy email tồn tại?"}
    E -->|Có| R{"find lại cùng issuer và subject?"}
    E -->|Chưa| W["Ghi user, link, audit, outbox"]
    W -->|Commit| C["Hồ sơ mới · 200"]
    W -->|Vi phạm constraint và rollback| R
    W -->|Lỗi khác và rollback| B["503 nếu dependency DB không sẵn sàng · 500 mặc định"]
    R -->|Có| I
    R -->|Không| Q["ACCOUNT_LINK_REQUIRED · 409"]
```

Optimistic version phục vụ cập nhật entity, còn uniqueness ở database phân xử insert đồng thời. Nếu transaction tạo hồ sơ lỗi thì audit và outbox cùng rollback. `MeBootstrapWebIntegrationTest` có case cạnh tranh, đọc lại sau commit, email conflict và rollback. `MeAccessTokenWebIntegrationTest` đi qua resource-server filter. `OAuthAccountConcurrentLinkingTest` kiểm uniqueness trong persistence. Đây là mô tả test cases có sẵn.

### Đối chiếu NIT-177, NIT-197 và NIT-198

| Task | Bằng chứng trong repo | Giới hạn phạm vi |
|---|---|---|
| NIT-177 | **Implemented** với JIT provisioning qua `ProfileBootstrapService` và `MeController`. Atomic user/link/audit/outbox, verified email và đọc lại dưới concurrent requests. | Trạng thái review/release cần xác nhận ngoài source. |
| NIT-197 | **Implemented** với issuer-aware lookup và mapping từ `(iss, sub)` đến business UUID đã liên kết. Xem migrations issuer, `OAuthAccount.link` và commit `558a215`. | Email trùng trả 409. Checkout greenfield không cần migration dữ liệu legacy. |
| NIT-198 | **Implemented** với entry point `GET /api/v1/me`, response contract và trường hợp profile mới/cũ trong tests. | Việc gọi theo đúng thứ tự từ frontend và gateway nằm ngoài phạm vi repo này. |

## Thiết kế nội bộ learner

```mermaid
flowchart LR
    M["MeController"] --> P["ProfileBootstrapService"]
    AD["AdminUserController"] --> AS["AdminUserService"]
    AS --> K["KeycloakAdminClient → Keycloak Admin API"]
    AS --> KS["KeycloakSyncRepository"]
    J["KeycloakSyncJob"] --> KS
    J --> K
    AS --> A
    AS --> E
    KS --> DB
    H["AuthController"] --> R["UserRegistrationService / EmailVerificationService"]
    I["InternalAccountController"] --> S["AccountStateService"]
    P & S --> O["OAuthAccountRepository"]
    R & P --> U["UserRepository"]
    R --> VT["EmailVerificationTokenRepository"]
    R & P --> A["AuditApi → AuditService"]
    R --> SE["SecurityEventApi → SecurityEventService"]
    P --> E["IdentityEventPublisher → OutboxApi"]
    R --> OB["OutboxApi"]
    O & U & VT & A & SE & E & OB --> DB[("learner_db")]
```

```mermaid
classDiagram
    class User {
        +provisioned(email, displayName, emailVerifiedAt)
        +verifyEmail(verifiedAt)
        +disable()
        +lock()
        +unlock()
        +isActive()
        +getRowVersion()
    }
    class OAuthAccount {
        +link(user, issuer, provider, subject, email)
    }
    class ProfileBootstrapService {
        +bootstrap(jwt) MeResponse
    }
    class AccountStateService {
        +lookup(issuer, subject) AccountState
        +page(after, limit) AccountStatePage
    }
    OAuthAccount "*" --> "1" User : user
    User "1" <-- "*" AbstractUserToken : user
    AbstractUserToken <|-- EmailVerificationToken
    AbstractUserToken <|-- RefreshToken
    AbstractUserToken <|-- PasswordResetToken
    ProfileBootstrapService --> UserRepository
    ProfileBootstrapService --> OAuthAccountRepository
    ProfileBootstrapService --> IdentityEventPublisher
    AccountStateService --> OAuthAccountRepository
```

| Module | Package, cấu hình, contract và kiểm thử |
|---|---|
| `identity` | `web`, `service`, `domain`, `repository`, `dto`. Mapper là method trong service, không có layer mapper độc lập. `AuthController` dùng `@PublicEndpoint`, `MeController` dùng `@ProfileBootstrapEndpoint`, `InternalAccountController` dùng `@InternalAccountReadEndpoint`, `AdminUserController` dùng `@AdminEndpoint` cấp class. `services/learner/src/main/resources/application.yml` khai báo public POST allowlist, internal audience và unprovisioned principal. Migration ở `db/migration/identity`, contract cho auth, profile và internal lookup ở hai file OpenAPI. Nhóm admin mới chưa có trong contract. Unit test gồm `IdentityDomainTest`, `UserRegistrationServiceTest`, `EmailVerificationServiceTest` và `LearnerAccountResolverTest`. Integration test gồm `IdentityRepositoryTest`, `AuthRegistrationWebIntegrationTest` và các test bootstrap/internal API. |
| `administration` | `api`, `dto`, `service`, `repository`, `domain`. `AuditApi` và `SecurityEventApi` map DTO view rồi ủy quyền service. `AuditService.record` tham gia transaction caller bằng `MANDATORY`. `SecurityEventService` sở hữu transaction riêng khi được gọi từ luồng registration/verification. `AuditRedactor` và `SecurityEventSanitizer` làm sạch dữ liệu trước khi ghi. `AuditLogRepository` và `SecurityEventRepository` đọc các bản ghi. Không có controller, REST contract hay role quản trị dành riêng cho module trong runtime này. Migration ở `db/migration/administration`. Test gồm `AuditLogTest`, `SecurityEventTest`, `AuditApiTest`, `SecurityEventApiTest`. |
| `progress` và `flashcard` | Package boundary, schema migration và architecture test đã có. Application service, domain, repository, mapper, DTO, controller, auth policy và contract đều thuộc phạm vi **Planned**. |

## Quản trị tài khoản và đồng bộ Keycloak {#admin-accounts}

`AdminUserController` và `AdminUserService` triển khai đường chạy NIT-111 trong source hiện tại. Trạng thái learner thuộc `User`. Realm roles thuộc Keycloak. Sáu operation có trong `nitrogen-api.yaml`; `AdminUserIntegrationTest` đối chiếu mọi response với contract. Gateway công khai không mở route admin. `EndpointAuthorizationTest` của learner đã liệt kê các route này với `EndpointAccess.ADMIN`. Xem [API catalog và sai khác contract]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}#api-contract-audit).

Kế hoạch `plans/identity-access-completion-plan.md` gộp NIT-111 và NIT-199 vào quản trị tài khoản. Source hiện có sync bền vững cho trạng thái khóa, kiểm ADMIN hiện thời, audit và role mutation. Reset OTP và mô hình operation status riêng cho mọi lệnh quản trị chưa có endpoint. `AdminUserIntegrationTest` dùng PostgreSQL cùng `FakeKeycloak` để kiểm giao dịch, retry, hai admin đồng thời và reconciliation sau timeout. `KeycloakAdminClientRealmTest` gọi Keycloak thật cho role/trạng thái. Các test service ấy bổ sung cho inventory và caller matrix của toàn service.

### Tìm và đọc tài khoản

`AdminUserService.search` query theo email hoặc display name, lọc theo `AccountStatusFilter` và sort `createdAt DESC, id ASC`. `KeycloakSyncRepository.statuses` nạp trạng thái sync theo batch. `AdminUserService.get` đọc role hiệu lực qua Keycloak Admin API nếu đã có link. `AdminUserSummary.keycloakSync` có thể null, hoặc là `PENDING`, `SUCCEEDED`, `FAILED`. Hai operation đọc dựa vào `@AdminEndpoint` và xác thực account state ở filter. Kiểm role trực tiếp với Keycloak nằm ở đường ghi.

### Khóa hoặc mở khóa

```mermaid
sequenceDiagram
    actor A as Admin
    participant C as AdminUserController
    participant S as AdminUserService
    participant D as learner_db
    participant K as KeycloakAdminClient
    participant O as IdentityEventPublisher
    A->>C: POST lock hoặc unlock + reason
    C->>S: lock / unlock(actor, userId, reason)
    S->>D: AdminLeaseRepository.tryAcquire
    S->>D: Đọc target và kiểm actor ACTIVE
    S->>K: roles(actor.subject) · kiểm ADMIN hiện thời
    S->>D: BEGIN · xác nhận còn giữ lease
    alt Trạng thái đã đúng
        Note over S,D: Nếu sync FAILED thì request lại
    else Đổi trạng thái
        S->>D: User.lock hoặc unlock · saveAndFlush
        S->>D: AuditApi.record
        S->>O: userStatusChanged cho từng OAuth link Keycloak
        O->>D: Outbox record với row_version sau flush
        S->>D: KeycloakSyncRepository.request nếu có link
    end
    S->>D: COMMIT · trả lease
    C-->>A: 200 AdminUserSummary
```

Mọi mutation chạy tuần tự trên các replica nhờ lease một phút trong `identity.admin_lease`; chờ quá 5 giây thì trả `503`. Actor phải ACTIVE ở learner và có role ADMIN hiện tại ở Keycloak. `lock` từ chối khóa chính mình. Vì người gọi luôn là ADMIN đang hoạt động và không tự gỡ được mình, luôn còn ít nhất một ADMIN. `User.isBlocked` gộp `LOCKED` và `DISABLED`. Mở khóa đưa user đã xác minh email về `ACTIVE`, còn user chưa xác minh về `PENDING`. Nếu Keycloak chưa trả được role actor, mutation trả `503 SERVICE_UNAVAILABLE` và không đổi gì. Không transaction nào mở trong lúc gọi Keycloak.

Sau commit, `OutboxPublisher` phát trạng thái account cho các projection. Keycloak sync là đường độc lập để chặn/bật user phía IdP.

### Job đồng bộ IdP

```mermaid
sequenceDiagram
    participant J as KeycloakSyncJob.syncPending
    participant R as KeycloakSyncRepository
    participant B as learner_db
    participant K as KeycloakAdminClient
    J->>R: claim(now, now + 2 phút, 5)
    R->>B: FOR UPDATE SKIP LOCKED và ghi lease
    R-->>J: Claim gồm userId, revision, attempts
    J->>B: Đọc OAuth link và status hiện tại
    J->>K: setEnabled(subject, !blocked)
    opt Đang bị chặn
        J->>K: logout(subject)
    end
    alt Thành công
        J->>R: finish SUCCEEDED nếu revision còn khớp
    else User đã thiếu ở Keycloak
        J->>R: finish FAILED
    else Dependency lỗi
        J->>R: retry với backoff tối đa 5 phút
    end
```

Job chạy profile `web` khi có `nitrogen.keycloak-admin.realm-url`, mặc định fixed delay 5 giây. `KeycloakSyncRepository.request` coalesce theo user, tăng revision và giữ lease đang có. `finish` chỉ kết thúc revision hiện hành, yêu cầu mới còn `PENDING`. Lỗi tạm thời retry không giới hạn, delay 5s, 10s, 20s đến tối đa 5 phút, log mức lỗi sau năm lần. Keycloak 404 xác nhận user mất thì đánh dấu `FAILED`. Các cuộc gọi IdP của job diễn ra sau transaction claim.

### Thay đổi realm role

`AdminUserController.grantRole/revokeRole` hỗ trợ `TEACHER` và `ADMIN`. `AdminUserService.changeRole` lấy cùng lease, recheck actor và tra OAuth link của target. Tự thu hồi ADMIN trả `409 ADMIN_SELF_CHANGE`. Thiếu link trả `409 ACCOUNT_LINK_REQUIRED`. Nếu role hiệu lực đã đúng, trả 204 và không thêm audit. Khi cấp role mới, `applyRole` gọi logout trước khi grant để phiên cũ không được nâng role mà chưa đi qua OTP của realm. Lệnh đổi role gọi Keycloak trực tiếp. Nếu timeout, service đọc lại role để phân biệt đã áp dụng và chưa áp dụng. Lệnh gỡ chỉ xóa role gán trực tiếp; role còn lại từ group hay role khác trả `409 ROLE_INHERITED`. Audit ghi `USER_ROLE_GRANT_REQUESTED` hoặc `USER_ROLE_REVOKE_REQUESTED` trước khi gọi, rồi kết quả với hậu tố `_SUCCEEDED`, `_FAILED` hoặc `_UNCONFIRMED` (không đọc lại được, trả 503; gọi lại là an toàn).

`KeycloakAdminConfig` bind `KeycloakAdminProperties`. `KeycloakAdminClient` dùng `ServiceTokenInterceptor.create` và client `learner-service` với quyền `realm-management/view-users, manage-users` trong realm. Cùng helper interceptor được dùng cho `LearnerAccountClient` của replica với scope `accounts:read`, còn kết nối Admin API dùng URL, secret và chính sách timeout riêng. Xem [setup Keycloak Admin]({{ '/developer/setup.html' | relative_url }}#keycloak-admin-client).

## API tài khoản nội bộ

Authoring, delivery và notification dùng API của learner để đồng bộ trạng thái tài khoản. Cả hai endpoint yêu cầu token service có scope `accounts:read`.

| Endpoint | Hành vi |
|---|---|
| `GET /internal/v1/accounts/lookup?issuer=…&subject=…` | Trả UUID, trạng thái và phiên bản của tài khoản đã liên kết. Danh tính chưa liên kết trả `404 ACCOUNT_NOT_FOUND`. |
| `GET /internal/v1/accounts` | Trả danh sách tài khoản đã liên kết để backfill. Bỏ qua cursor ở lần gọi đầu, sau đó dùng `nextCursor` trong mỗi phản hồi làm `after` cho đến khi giá trị này là null. Kích thước trang mặc định là 500 và tối đa là 1000. |

Xem schema của request và response tại `contracts/openapi/learner-internal-api.yaml`. Giữ `/internal/**` trong mạng nội bộ.

API nội bộ đọc trạng thái tài khoản. `AdminUserService.changeStatus` ở nhóm API quản trị phát `core.UserStatusChanged` cho mỗi OAuth link Keycloak của tài khoản thực sự đổi trạng thái.

## Bảng dữ liệu

Sơ đồ database theo service ở [thiết kế hệ thống]({{ '/developer/architecture/overview.html' | relative_url }}).

| Bảng | Nội dung |
|---|---|
| `users` | `id` (UUID dùng trong mọi service), `email`, `display_name`, `status` (`PENDING`, `ACTIVE`, `LOCKED`, `DISABLED`), `password_hash`, `email_verified` |
| `user_roles` | Bảng còn trong DDL. Role runtime do Keycloak cấp. |
| `keycloak_sync` | Công việc đồng bộ trạng thái sang Keycloak theo business UUID, revision và retry |
| `oauth_accounts` | Liên kết người dùng với danh tính bên ngoài qua khóa duy nhất gồm `issuer` và `provider_subject` |
| `email_verification_tokens` | Hash token xác minh email, hạn và thời điểm dùng |
| `refresh_tokens`, `password_reset_tokens` | Không có endpoint nào dùng |
