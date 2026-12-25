---
permalink: /developer/security/authentication-and-authorization.html
layout: default
title: "Authentication và authorization"
last_reviewed: 2026-12-25
lang: vi
ref: developer/security/authentication-and-authorization
---

# Authentication và authorization

Keycloak cấp access token qua OIDC. Mỗi API bật Resource Server bằng issuer và JWKS để xác minh JWT, sau đó kiểm tra principal, role, scope và quyền sở hữu tài nguyên.

## HTTP request lifecycle {#http-request-lifecycle}

Ví dụ `GET /api/v1/practice-attempts/{attemptId}` trên delivery. Request qua embedded Tomcat và servlet filter trước khi tới MVC. Annotation quyền chạy trên proxy của controller, còn kiểm quyền trên attempt chạy trong service.

```mermaid
sequenceDiagram
    actor C as Client
    participant H as Embedded Tomcat
    participant F as CorrelationIdFilter
    participant S as Spring Security FilterChainProxy
    participant J as BearerTokenAuthenticationFilter
    participant D as NimbusJwtDecoder
    participant V as NitrogenJwtAuthenticationConverter
    participant R as KnownUserAccountResolver
    participant M as DispatcherServlet
    participant W as PracticeAttemptController
    participant A as PracticeAttemptService
    participant P as PracticeAttemptRepository
    participant B as delivery_db
    C->>H: GET attemptId + Authorization Bearer
    H->>F: Servlet filter chain
    F->>S: Correlation-ID vào MDC và response header
    S->>J: JWT bearer authentication
    J->>D: decode và validate
    D-->>J: Jwt đã xác minh
    J->>V: convert(jwt)
    V->>R: resolve(jwt)
    R->>B: KnownUserService.find(issuer, subject)
    R-->>V: Active(userId)
    V-->>J: NitrogenAuthenticationToken
    Note over S,J: Authentication vào SecurityContext
    S->>M: URL đã qua authorization filter
    M->>W: Bind UUID, resolve Authentication, method security
    W->>A: findById(attemptId, AuthenticatedUser.principal)
    Note over A,B: Spring transaction interceptor mở read-only transaction
    A->>P: findById(attemptId)
    P->>B: SELECT trong practice schema
    B-->>A: PracticeAttempt nếu tồn tại
    Note over A: PracticeAttemptAccessPolicy.requireRead
    A-->>W: PracticeAttemptSummary · kết thúc transaction
    W-->>M: DTO
    M-->>F: Jackson serialize JSON · 200
    F-->>C: Response và X-Correlation-ID
    Note over F: Log method, path, status, duration rồi clear MDC
```

| Ranh giới | Implementation |
|---|---|
| Dependency Injection | Các lớp `*Application` khởi động Spring dưới `vn.nitrogen`. Constructor injection nối controller, application service và repository. `SecurityConfig` / `JwtDecoderConfig` khai báo bean. Spring Data cung cấp proxy JPA. Spring AOP bọc service có `@Transactional` và method security. |
| Authentication context | `SecurityContextHolder` của Spring Security giữ `Authentication` cho request stateless. MVC có thể inject `Authentication` hoặc `@AuthenticationPrincipal`. `AuthenticatedUser.principal` kiểm kiểu `NitrogenPrincipal`. `id` dùng UUID đã resolve. Với token chưa provision, helper từ chối dùng tên principal làm UUID nghiệp vụ. |
| Validation | MVC đọc JSON và bind UUID/query, Bean Validation kiểm DTO `@Valid` và constraint method. Service kiểm dữ liệu phụ thuộc nghiệp vụ, ví dụ enum parse và active attempt. Binding parameter có thể lỗi 400 trước khi proxy method security xử lý lời gọi. |
| Transaction | Read-only ở `PracticeAttemptService` mặc định, `start` mở transaction ghi. JIT provisioning dùng `TransactionTemplate` sau khi vào service `NEVER`. Cấu hình tắt Open Session in View. HTTP lookup từ replica diễn ra trước khi vào transaction nghiệp vụ. |
| Exception | Tầng filter dùng `ProblemAuthenticationEntryPoint`. Tầng MVC dùng `SecurityExceptionHandler` (ưu tiên cao) cho lỗi Spring Security và `GlobalExceptionHandler` cho validation, business error và lỗi bất ngờ. |
| Correlation | `CorrelationIdFilter.doFilter` chạy sớm, chuẩn hóa `X-Correlation-ID`, gắn MDC và header, rồi log và clear MDC trong `finally`. UUID correlation được đưa vào outbox qua `CorrelationId.currentUuidOrNew`. |

## Access token authentication

```mermaid
sequenceDiagram
    actor W as Web client
    participant K as Keycloak
    participant F as BearerTokenAuthenticationFilter
    participant D as NimbusJwtDecoder
    participant V as NitrogenJwtAuthenticationConverter
    W->>K: Authorization Code + PKCE S256 challenge
    K-->>W: Authorization code
    W->>K: Token endpoint · code + verifier
    K-->>W: Access và refresh token
    W->>F: Bearer access token
    F->>D: decode
    opt Cache JWKS cần nạp
        D->>K: JWKS endpoint
        K-->>D: Public key set
    end
    Note over D: RS256, iss, aud, sub, exp, nbf, typ
    D-->>F: Jwt
    F->>V: convert · azp + principal type + audience
    Note over V: User token gọi AccountResolver
    V-->>F: Authentication
```

`JwtDecoderConfig.nitrogenJwtDecoder` cấu hình RS256 và JWKS URI. `NitrogenJwtValidators.create` ghép điều kiện issuer chính xác, audience chấp nhận, subject có giá trị, hạn bắt buộc `exp`, kiểm `nbf` nếu có và payload `typ=Bearer` mặc định. Converter bắt buộc loại principal, `azp` và audience phù hợp riêng cho user/service. `sub` của Keycloak là external identity cùng issuer. `NitrogenPrincipal.userId()` là `identity.users.id`, được lấy qua resolver.

| Kết quả filter | HTTP |
|---|---|
| Thiếu token cho endpoint cần xác thực | `401 UNAUTHENTICATED`, challenge Bearer |
| JWT không hợp lệ hoặc principal bị reject | `401 UNAUTHENTICATED`, `WWW-Authenticate` với `invalid_token` khi đó là lỗi bearer token |
| Account inactive hoặc unknown ở replica service | `401 UNAUTHENTICATED` |
| Cần JWKS nhưng không tải được, hoặc không xác minh được account state | `503 SERVICE_UNAVAILABLE` |
| Token hợp lệ, đã xác thực, thiếu method permission | `403 ACCESS_DENIED` |
| Tài nguyên riêng không thuộc principal | `404 ATTEMPT_NOT_FOUND` với policy practice |

Learner có thêm `NitrogenUnprovisionedPrincipal`, chỉ có `PRINCIPAL_UNPROVISIONED` để gọi `GET /api/v1/me` bên cạnh các route công khai. Các endpoint đòi principal đã provision từ chối bằng 403. Thao tác tạo hồ sơ kiểm claim email. Xem [luồng identity]({{ '/developer/services/identity.html' | relative_url }}#profile-bootstrap).

### Token validation failure

```mermaid
sequenceDiagram
    participant F as BearerTokenAuthenticationFilter
    participant D as JwtDecoder
    participant V as NitrogenJwtAuthenticationConverter
    participant P as ProblemAuthenticationEntryPoint
    F->>D: JWT
    alt Chữ ký, thời gian hoặc claim không hợp lệ
        D-->>F: Authentication failure
        F->>P: Bearer authentication failure
        P-->>F: 401 UNAUTHENTICATED
    else Không tải được JWKS cần thiết
        D-->>F: AuthenticationServiceException
        F->>P: Auth failure handler cấu hình trong SecurityConfig
        P-->>F: 503 SERVICE_UNAVAILABLE
    else Jwt hợp lệ nhưng client hoặc principal claim không được phép
        F->>V: convert(jwt)
        V-->>F: InvalidBearerTokenException
        F->>P: invalid_token
        P-->>F: 401 UNAUTHENTICATED
    end
```

### Account resolution failure

```mermaid
sequenceDiagram
    participant V as NitrogenJwtAuthenticationConverter
    participant R as AccountResolver
    participant F as BearerTokenAuthenticationFilter
    participant P as ProblemAuthenticationEntryPoint
    V->>R: resolve(jwt)
    alt Inactive hoặc Unknown ngoài learner
        R-->>V: Không cấp principal user
        V-->>F: InvalidBearerTokenException
        F->>P: invalid_token
        P-->>F: 401
    else Unavailable
        R-->>V: Không xác minh được nguồn trạng thái
        V-->>F: AccountResolutionUnavailableException
        F->>P: Xử lý dependency outage
        P-->>F: 503
    end
```

## Xác thực giữa các service

```mermaid
sequenceDiagram
    participant R as KnownUserAccountResolver / KnownUserBackfill
    participant C as LearnerAccountClient
    participant K as Keycloak
    participant V as Learner JWT converter
    participant I as InternalAccountController
    R->>C: lookup hoặc page
    opt Cần service token mới
        C->>K: client_credentials + scope accounts:read
        K-->>C: JWT aud nitrogen-learner-internal
    end
    C->>V: GET internal account API với Bearer JWT
    V->>I: NitrogenServicePrincipal + SCOPE_accounts:read
    Note over V,I: InternalAccountReadEndpoint kiểm kiểu principal và scope
    I-->>C: AccountState hoặc AccountStatePage
```

JWT service skip account resolver. Các client `authoring-service`, `delivery-service` và `notification-service` dùng secret riêng. Token mang `nitrogen_principal_type=service`, `azp` đúng allowlist và audience nội bộ. API learner kiểm cả principal type và scope. Mọi call đi qua [API catalog]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}#api-contract-audit).

## Vòng đời token

### Refresh và logout

Access token sống 5 phút (`accessTokenLifespan=300`). API cho lệch giờ tối đa 60 giây, nên token bị từ chối muộn nhất 6 phút sau khi phát hành. Refresh token chỉ gửi tới Keycloak, không gửi tới API.

| Tình huống | Hành vi |
|---|---|
| Refresh thành công | Keycloak trả access token và refresh token mới; refresh token cũ hết dùng được |
| Dùng lại refresh token cũ | 400 `invalid_grant`, và refresh token mới nhất cũng bị từ chối: người dùng phải đăng nhập lại |
| Logout | Refresh token bị từ chối. Access token đã phát vẫn có thể hợp lệ tới khi hết hạn, tính cả phần bù lệch giờ. |
| Không refresh trong 30 phút, hoặc phiên quá 10 giờ | Phiên hết hạn, phải đăng nhập lại |

Client web phải:

- chỉ chạy một lần refresh tại một thời điểm, kể cả giữa các tab: hai lần refresh song song bằng cùng một token làm mất phiên;
- khi API trả 401, refresh một lần rồi gọi lại; refresh trả `invalid_grant` thì chuyển sang đăng nhập;
- khi API trả 503, giữ token và thử lại sau, không đăng xuất người dùng;
- khi logout, gọi endpoint logout của Keycloak và xoá access token đang giữ.

### Cache JWKS và xoay khóa

Mỗi instance cache JWKS 5 phút. Gặp `kid` chưa biết, service tải lại JWKS ngay, nên khóa mới dùng được không cần restart. Kết nối JWKS timeout sau 2 giây, đọc sau 3 giây.

Xoay khóa theo kế hoạch trong Keycloak Admin Console (**Realm settings → Keys → Providers**):

1. Thêm provider `rsa-generated` với priority cao hơn provider hiện tại. Keycloak ký bằng khóa mới và vẫn công bố khóa cũ.
2. Chờ ít nhất 10 phút để mọi access token ký bằng khóa cũ hết hạn. Trong thời gian này token của cả hai khóa đều hợp lệ.
3. Xóa provider cũ.

Nếu khóa bị lộ, thêm khóa mới và xóa khóa cũ ngay. Service có thể còn tin khóa cũ tối đa 5 phút do cache; restart các service để bỏ cache lập tức. Người dùng nhận 401 và cần refresh.

### Keycloak tạm không sẵn sàng

| Tình huống | Kết quả tại API |
|---|---|
| Token ký bằng khóa còn trong cache | Xác minh chữ ký bình thường, tối đa 5 phút kể từ lần tải JWKS gần nhất |
| Cache hết hạn, `kid` chưa biết, hoặc service vừa khởi động | 503 `SERVICE_UNAVAILABLE`; không bỏ qua bước kiểm chữ ký |
| Đăng nhập, refresh, logout | Không thực hiện được |
| Keycloak hoạt động lại | Request kế tiếp tự tải lại JWKS, không cần restart |

Khi authoring, delivery hoặc notification cần token service mới để tra bản sao thiếu hoặc đã quá hạn, sự cố Keycloak cũng làm lần tra cứu đó thất bại. Readiness không phụ thuộc Keycloak nên instance không bị loại khỏi load balancer.

Mỗi request mang `kid` lạ đều tạo một lần tải JWKS và service không tự giới hạn số lần, nên cần giới hạn tần suất request ở gateway.

### Test kiểm chứng

- `AccessTokenTest` ở cả bốn service (bộ test chung `AbstractAccessTokenTest`): `iss`, `aud`, hạn dùng, chữ ký, ID token, xoay khóa và mất JWKS.
- `KeycloakTokenLifecycleTest` ở `nitrogen-platform`: Keycloak thật với realm của repo, kiểm TTL, refresh rotation, logout và xoay khóa.

## Phân loại principal

`NitrogenJwtAuthenticationConverter` nhận một token khi cả ba điều kiện khớp; còn lại trả 401.

| Loại | `nitrogen_principal_type` | `azp` thuộc | `aud` chứa | Kết quả |
|---|---|---|---|---|
| Người dùng | `user` | `user-clients` | `audience` | `NitrogenPrincipal`; authority `ROLE_*`, `SCOPE_*`, `PRINCIPAL_USER` |
| Service | `service` | `service-clients` | một giá trị của `service-audiences` | `NitrogenServicePrincipal`; authority `SCOPE_*` |

Role đọc từ `realm_access.roles` và claim `roles`, chỉ giữ `STUDENT`, `TEACHER`, `ADMIN`. `ProfileBootstrapService.toResponse` dùng cùng hàm đọc role cho `MeResponse`. Keycloak là nguồn role hiệu lực.

## AccountResolver

`AccountResolver.resolve(jwt)` trả `Active(userId)`, `Inactive`, `Unknown` hoặc `Unavailable`. `JwtDecoderConfig` chọn resolver theo thứ tự:

1. Bean `AccountResolver` do service cung cấp; sử dụng nguồn trạng thái người dùng có thẩm quyền (database sở hữu hoặc projection được đồng bộ).
2. `ClaimAccountResolver`, chỉ khi `allow-claim-account-resolver=true` và profile là `test` (không kèm `local`, `dev`, `staging` hoặc `prod`): đọc UUID từ claim `user-id-claim`.
3. Resolver luôn trả `Unavailable`, để thiếu cấu hình thì từ chối chứ không cho qua.

## Bản sao tài khoản

Authoring, delivery và notification resolve danh tính qua `KnownUserAccountResolver`. Bản sao phải đủ mới, hoặc được xác minh lại qua learner để dùng trạng thái active. Xem [account projection, retry và backfill]({{ '/developer/architecture/messaging.html' | relative_url }}#account-projection). Nếu gặp 503, log `Cannot verify account state with learner` giúp đối chiếu learner, Keycloak, timeout, cấu hình client secret và DB riêng của service.

### Khóa và mở khóa tài khoản

Learner coi `PENDING`, `LOCKED` và `DISABLED` là inactive. `AdminUserService.lock/unlock` commit trạng thái cùng audit, outbox và yêu cầu đồng bộ IdP. Sau commit, learner từ chối request dựa trên trạng thái mới. Ba replica chặn sau khi nhận account event hoặc xác minh lại trạng thái qua learner. `KeycloakSyncJob` đồng bộ `enabled` và kết thúc session khi khóa. Access token đã phát vẫn được resource server kiểm signature, expiry, role và trạng thái account riêng.

Realm local dùng `nitrogen browser` và realm role `mfa-required` cho TEACHER/ADMIN. Flow browser yêu cầu OTP với role này và có nhánh OTP cho user đã cấu hình. `KeycloakAdminClient.logout` trước grant nhằm yêu cầu phiên sau đi qua flow xác thực mới. Chi tiết ở [quản trị tài khoản]({{ '/developer/services/identity.html' | relative_url }}#admin-accounts).

## Phân quyền

Mỗi endpoint gắn đúng một annotation quyền trong `vn.nitrogen.platform.security.access`, trên method hoặc trên class. Thiếu, trùng, hoặc dùng thẳng `@PreAuthorize` thì `GlobalArchitectureTest` đỏ.

| Annotation | Không token | Chưa có hồ sơ | STUDENT hoặc không role | TEACHER | ADMIN | Service có `accounts:read` |
|---|---|---|---|---|---|---|
| `@PublicEndpoint` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `@ProfileBootstrapEndpoint` | 401 | ✓ | ✓ | ✓ | ✓ | 403 |
| `@AuthenticatedEndpoint` | 401 | 403 | ✓ | ✓ | ✓ | 403 |
| `@TeacherEndpoint` | 401 | 403 | 403 | ✓ | ✓ | 403 |
| `@AdminEndpoint` | 401 | 403 | 403 | 403 | ✓ | 403 |
| `@InternalAccountReadEndpoint` | 401 | 403 | 403 | 403 | 403 | ✓ |

- Role lấy từ token: `STUDENT`, `TEACHER`, `ADMIN` thành authority `ROLE_*`.
- Chỉ learner chấp nhận token service và token hợp lệ của người dùng chưa có hồ sơ. Ở service có bản sao, danh tính chưa biết nhận `401` sau khi learner xác nhận chưa có liên kết. Tra cứu thất bại trả `503`.
- URL của `@PublicEndpoint` phải có trong `nitrogen.security.public-post-endpoints`.

| Service | Endpoint | Nhóm |
|---|---|---|
| Learner | `POST /api/v1/auth/registrations`, `POST /api/v1/auth/email-verifications` | Public |
| Learner | `GET /api/v1/me` | Profile bootstrap |
| Learner | `GET /api/v1/admin/users`, `GET /api/v1/admin/users/{userId}`, lock/unlock và grant/revoke | Admin. Các mutation kiểm lại role hiệu lực với Keycloak. |
| Learner | `GET /internal/v1/accounts`, `GET /internal/v1/accounts/lookup` | Internal account read |
| Delivery | `POST` và `GET /api/v1/practice-attempts`, `GET /api/v1/practice-attempts/{attemptId}` | Authenticated; chỉ chủ lượt làm bài |

Authoring và Notification chưa có API. Khi thêm endpoint, khai nó trong `EndpointAuthorizationTest` của service: test gọi mọi endpoint bằng mọi loại người gọi, và đỏ nếu có endpoint chưa khai.

### Kiểm role và quyền sở hữu

```mermaid
sequenceDiagram
    participant M as DispatcherServlet
    participant P as Method security interceptor
    participant W as PracticeAttemptController
    participant S as PracticeAttemptService
    participant A as PracticeAttemptAccessPolicy
    M->>P: Invoke controller proxy
    alt Thiếu authority theo annotation
        P-->>M: AuthorizationDeniedException
        Note over M: SecurityExceptionHandler trả 403
    else Đủ quyền endpoint
        P->>W: findById
        W->>S: findById(attemptId, principal)
        S->>A: requireRead(principal, attempt)
        alt Là owner
            A-->>S: Cho đọc
            S-->>M: 200 summary
        else Khác owner kể cả ADMIN
            A-->>S: ATTEMPT_NOT_FOUND
            Note over S,M: GlobalExceptionHandler trả 404
        end
    end
```

`@TeacherEndpoint` kiểm user principal và vai trò TEACHER hoặc ADMIN. `@AdminEndpoint` kiểm user principal và ADMIN. Practice dùng `@AuthenticatedEndpoint` để phân quyền chức năng rồi áp dụng quyền owner trong service. Role claim được giữ tới lần phát token tiếp theo, còn account state có kiểm tra freshness riêng.

### Quyền trên bản ghi

Service layer load bản ghi, gọi lớp con của `AccessPolicy<T>`, rồi mới trả dữ liệu hoặc đổi trạng thái:

| Người gọi | `requireRead` | `requireModify` | `requireReview` |
|---|---|---|---|
| Chủ sở hữu | ✓ | ✓ | Không, kể cả khi được phân công |
| Reviewer được phân công, còn role `TEACHER` hoặc `ADMIN` | ✓ | Không | ✓ |
| `ADMIN` khác | ✓ | Không | Không |
| Người khác | Không | Không | Không |

Tài nguyên có người duyệt thì ghi đè `reviewersOf`. Dữ liệu riêng tư thì siết `canRead` và ghi đè `denied()` để trả 404: lượt làm bài chỉ chủ đọc được, `ADMIN` cũng nhận 404.

Lấy người gọi bằng `@AuthenticationPrincipal NitrogenPrincipal` trong controller, hoặc `AuthenticatedUser.principal(...)` / `AuthenticatedUser.id(...)` ở chỗ khác. Không lấy user id từ body hay path.

## Cấu hình

`nitrogen.security.jwt.issuer-uri` bật JWT resource server. Profile `local` cung cấp issuer và URL JWKS của Keycloak cho tiến trình chạy trên máy. Compose ghi đè URL JWKS để container kết nối trực tiếp tới Keycloak.

| Thuộc tính `nitrogen.security.jwt.*` | Biến môi trường | Mặc định |
|---|---|---|
| `issuer-uri` | `NITROGEN_JWT_ISSUER_URI` | Local dùng `http://localhost:8180/realms/nitrogen`. Bắt buộc ở dev/prod. |
| `jwk-set-uri` | `NITROGEN_JWT_JWK_SET_URI` | Khi chạy trên máy, thêm `/protocol/openid-connect/certs` vào URL issuer local. Trong Compose dùng `http://keycloak:8080/realms/nitrogen/protocol/openid-connect/certs`. Bắt buộc ở dev/prod. |
| `audience` | `NITROGEN_JWT_AUDIENCE` | `nitrogen-api` |
| `token-type` | YAML | `Bearer` kiểm tra claim `typ` trong payload. Giá trị rỗng tắt bước kiểm tra này. |
| `user-clients` | `NITROGEN_JWT_USER_CLIENTS` | `nitrogen-web` |
| `service-clients` | `NITROGEN_JWT_SERVICE_CLIENTS` | `authoring-service`, `delivery-service`, `notification-service` |
| `service-audiences` | YAML của service | rỗng; learner: `nitrogen-learner-internal` |
| `allow-unprovisioned-users` | YAML của service | `false`, bật ở learner |
| `user-id-claim`, `allow-claim-account-resolver` | YAML | `sub`, `false` |

Session `STATELESS`, CSRF tắt vì chỉ dùng header `Authorization: Bearer`. Health, info, prometheus và Swagger mở công khai.

## Keycloak local

Khởi động Keycloak:

```bash
docker compose -f compose.local.yml --env-file .env.local \
  up -d keycloak
```

Keycloak chạy ở [http://localhost:8180](http://localhost:8180), dùng database `keycloak_db` và nạp realm từ `infra/keycloak/realms/nitrogen-realm.json`.

| Client | Loại | Dùng cho |
|---|---|---|
| `nitrogen-web` | Public, Authorization Code + PKCE | Token người dùng, `aud=nitrogen-api` |
| `authoring-service`, `delivery-service`, `notification-service` | Confidential, client credentials | Token service, `aud=nitrogen-learner-internal`, scope `accounts:read` |

## Chính sách đăng nhập

Keycloak kiểm tra mật khẩu, khóa tạm tài khoản và ghi event đăng nhập; service không tự viết login. Cấu hình nằm trong `infra/keycloak/realms/nitrogen-realm.json`.

### Mật khẩu

| Luật | Giá trị |
|---|---|
| Độ dài | 12–128 ký tự |
| Không được trùng | Username, email |
| Danh sách cấm | `infra/keycloak/password-blacklists/common-passwords.txt`, không phân biệt hoa thường |

Không bắt buộc chữ hoa, số hay ký tự đặc biệt. Policy chỉ áp dụng khi đặt hoặc đổi mật khẩu; mật khẩu cũ vẫn dùng được tới lần đổi tiếp theo.

### Khóa tạm

| Tình huống | Kết quả |
|---|---|
| Sai 5 lần | Khóa 5 phút |
| Sai 10 lần | Khóa 10 phút |
| Sai từ 15 lần | Khóa 15 phút (tối đa) |
| Sai 2 lần cách nhau dưới 1 giây | Khóa 1 phút, dù chưa đủ 5 lần |
| 12 giờ không có lần sai mới | Bộ đếm về 0 |

Khi bị khóa, nhập đúng mật khẩu cũng không tạo được phiên mới. Sai mật khẩu, tài khoản không tồn tại và tài khoản bị khóa đều trả cùng một thông báo để không lộ trạng thái tài khoản. Khóa tạm này không thay đổi `identity.users.status`; `DISABLED` là khóa nghiệp vụ riêng.

### Mở khóa

Tài khoản tự mở khi hết thời gian khóa. Để mở sớm, vào Admin Console → realm `nitrogen` → **Users** → chọn user → tắt **Temporarily locked**. Hoặc dùng `kcadm`:

```bash
docker compose --env-file .env.local -f compose.local.yml exec -T keycloak sh -c \
  '/opt/keycloak/bin/kcadm.sh config credentials --config /tmp/kcadm.config \
     --server http://localhost:8080 --realm master \
     --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD"'

docker compose --env-file .env.local -f compose.local.yml exec -T keycloak \
  /opt/keycloak/bin/kcadm.sh get users -r nitrogen --config /tmp/kcadm.config \
  -q username=<username> -q exact=true --fields id,username

docker compose --env-file .env.local -f compose.local.yml exec -T keycloak \
  /opt/keycloak/bin/kcadm.sh delete attack-detection/brute-force/users/<user-id> \
  -r nitrogen --config /tmp/kcadm.config
```

### Event đăng nhập

Event lưu trong database Keycloak 30 ngày và được ghi ra log container:

| Event | Mức log |
|---|---|
| `LOGIN` | INFO, nhờ `KC_SPI_EVENTS_LISTENER__JBOSS_LOGGING__SUCCESS_LEVEL=info` |
| `LOGIN_ERROR` | WARN; tài khoản đang khóa có `error="user_temporarily_disabled"` |
| `USER_DISABLED_BY_TEMPORARY_LOCKOUT` | INFO |

Event không chứa mật khẩu. Trường `username` ghi nguyên nội dung người dùng nhập nên có thể chứa email; cần che trường này trước khi chuyển log vào hệ thống tập trung.

### Áp dụng cho realm đang chạy

Import không ghi đè realm đã tồn tại. Mount thư mục `password-blacklists` và khởi động lại Keycloak **trước**, vì policy cần đọc được file. Sau đó xem khác biệt rồi mới áp dụng:

```bash
docker compose --env-file .env.local -f compose.local.yml up -d keycloak

export KEYCLOAK_ADMIN_USERNAME=... KEYCLOAK_ADMIN_PASSWORD=...
scripts/keycloak-apply.py
scripts/keycloak-apply.py --apply
```

`keycloak-apply.py` đồng bộ mọi cấu hình bảo mật trong file realm, không chỉ chính sách đăng nhập, nên cần đọc kỹ phần khác biệt trước khi thêm `--apply`.

### Kiểm chứng

```bash
./scripts/verify-keycloak-login-policy.sh
```

Script chạy trên container Keycloak tạm, cần Docker và Python 3, không đụng tới dữ liệu local.

Xem thêm [Identity]({{ '/developer/services/identity.html' | relative_url }}) và [REST conventions]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}).
