---
layout: default
permalink: /developer/decisions/0005-identity-authentication-and-revocation.html
title: "0005 Xác thực danh tính và thu hồi quyền"
lang: vi
ref: developer/decisions/0005-identity-authentication-and-revocation
last_reviewed: 2026-12-21
---

# 0005 Xác thực danh tính và thu hồi quyền

## Trạng thái
**Accepted.** Quyết định xác thực và phân quyền áp dụng cho các service Nitrogen.

## Bối cảnh
Nitrogen gồm bốn service `learner`, `authoring`, `delivery`, `notification` (ADR 0004). Keycloak quản lý danh tính, nhưng `identity.users.id` là UUID nghiệp vụ cần giữ ổn định. JWT hợp lệ không tự chứng minh tài khoản chưa bị khóa hay quyền chưa thay đổi.

## Quyết định

### Xác thực
- **Keycloak** là OIDC Provider: quản lý credential, session, reset password, MFA, phát access/refresh token. Spring Boot là OAuth2 Resource Server, không tự phát access token hoặc tự triển khai login/password grant.
- **Web:** `nitrogen-web` là public client, dùng Authorization Code + **PKCE S256**; cấm implicit flow và Resource Owner Password Credentials. Redirect URI/web origin được allowlist theo môi trường.
- **Service:** mỗi service gọi API nội bộ có client riêng (`authoring-service`, `delivery-service`, `notification-service`), là confidential client dùng **Client Credentials** và secret từ môi trường/secret storage, không commit secret. Scope theo nghiệp vụ, audience theo API đích.
- **API:** xác thực stateless qua `Authorization: Bearer`; không dùng cookie/session để xác thực resource API. Nếu sử dụng BFF/cookie phải đánh giá CSRF.

### Contract JWT và validation

| Claim | User | Service | Quy tắc |
|---|---|---|---|
| `iss` | URL realm nitrogen | như user | Phải đúng cấu hình issuer |
| `sub` | Keycloak user ID | Service account ID | Bắt buộc, khác `users.id` |
| `aud` | `nitrogen-api` | `nitrogen-learner-internal` | Chứa audience hợp lệ của API đích |
| `azp` | `nitrogen-web` | `<service>-service` | Thuộc client allowlist |
| `nitrogen_principal_type` | `user` | `service` | Đúng loại client |
| `typ` (payload) | `Bearer` | `Bearer` | Không dùng ID token gọi API |
| `scope` | `openid profile email` khi yêu cầu | `accounts:read` khi yêu cầu | Ánh xạ thành `SCOPE_*` |
| `realm_access.roles` | STUDENT/TEACHER/ADMIN | không dùng | Chỉ role hợp lệ thành `ROLE_*` |
| `exp`, `nbf` | `exp` bắt buộc | `exp` bắt buộc | Từ chối hết hạn, clock skew tối đa 60 giây |

- Access token TTL **300 giây**. Bật refresh rotation (`revokeRefreshToken=true`, `refreshTokenMaxReuse=0`). Refresh token không gửi tới API nghiệp vụ hay ghi log.
- `JwtDecoderConfig` kiểm tra chữ ký **RS256** bằng JWKS; `NitrogenJwtValidators` xác minh issuer, audience, subject, expiry và `typ`; `NitrogenJwtAuthenticationConverter` xác minh `azp`, audience và loại principal.
- **JWKS rotation:** công bố khóa mới trước khi bỏ khóa cũ, resource server phải làm mới JWKS theo `kid`. Không tắt signature validation nếu không lấy được khóa. Kiểm thử luân chuyển khóa bằng cách xác minh JWT trước và sau khi đổi `kid`.

### Liên kết định danh và principal
- Khóa danh tính là **(`iss`, `sub`)**; email không phải khóa danh tính, tuyệt đối không tự động liên kết legacy user chỉ vì trùng email.
- Learner sở hữu `identity.oauth_accounts` và `identity.users.id`. `oauth_accounts` ánh xạ identity ngoài tới UUID nghiệp vụ bằng khóa duy nhất theo issuer và subject. Bootstrap greenfield tạo link mới và trả conflict khi email đã thuộc tài khoản khác.
- `AccountResolver.resolve(jwt)` chuyển (`iss`, `sub`) sang `NitrogenPrincipal(userId, issuer, subject, roles)`, trả `Active(userId)`, `Inactive`, `Unknown`, `Unavailable`. Dùng Keycloak `sub` trực tiếp làm `users.id` trong production bị cấm.
- Learner resolver đọc DB; service khác dùng projection/tra cứu có nguồn tin cậy. `ClaimAccountResolver` chỉ cho **test** nếu bật cấu hình; cấm ở mọi môi trường triển khai, kể cả local/dev. Nếu không có resolver đáng tin cậy thì từ chối (fail closed).
- `/api/v1/me` là điểm truy cập hồ sơ của người gọi; khi tạo hồ sơ mới, chỉ sử dụng danh tính có `email_verified=true`, đảm bảo unique (`iss`, `sub`) và ghi user/link/audit/outbox trong cùng transaction.

### Phân quyền và thu hồi quyền
- User principal có `PRINCIPAL_USER`, `ROLE_*`, `SCOPE_*`; service principal chỉ có `SCOPE_*`. `@InternalAccountReadEndpoint` yêu cầu **service principal + SCOPE_accounts:read**, user token kể cả ADMIN không được truy cập.
- Annotation cho endpoint: `@PublicEndpoint`, `@ProfileBootstrapEndpoint`, `@AuthenticatedEndpoint`, `@TeacherEndpoint`, `@AdminEndpoint`, `@InternalAccountReadEndpoint`; ownership/reviewer kiểm tại service layer qua `AccessPolicy`.
- **Logout/revoke refresh token** ngăn làm mới token; access JWT đã phát hành **có thể hợp lệ tới `exp`**, không đảm bảo thu hồi tức thì.
- **Khóa tài khoản.** Learner sở hữu trạng thái tài khoản. Authoring, delivery và notification cập nhật bản sao qua event tài khoản và tra lại learner nếu bản sao thiếu hoặc quá hạn. Giới hạn mặc định là bốn phút, tối đa năm phút. Khi tra cứu thất bại, service từ chối quyền truy cập dựa trên trạng thái quá hạn. `AdminUserService` đổi trạng thái trong learner. `KeycloakSyncJob` đồng bộ enabled/logout sau commit. Các mutation admin kiểm role actor hiện tại qua Keycloak.
- Role trong JWT có thể cũ tới khi token hết hạn; thay đổi quyền nhạy cảm yêu cầu kiểm tra trạng thái/policy mới hoặc bổ sung cơ chế revocation riêng.

### HTTP error contract

| Tình huống | HTTP | Xử lý |
|---|---|---|
| Không có Bearer token | 401 | Unauthorized |
| JWT sai chữ ký, hết hạn, sai iss/aud/typ/azp/sub hoặc principal | 401 | `invalid_token` |
| Danh tính không hoạt động hoặc chưa liên kết ở service ngoài learner | 401 | Lỗi chung |
| Token người dùng hợp lệ chưa có liên kết tại learner | Tùy endpoint | Cho phép `GET /api/v1/me` tạo hồ sơ khi email đã xác minh. Các endpoint yêu cầu hồ sơ trả 403. |
| Thiếu scope/role hoặc không có ownership | 403 | `ACCESS_DENIED`; có thể dùng 404 để ẩn resource |
| Không lấy được trạng thái tài khoản | 503 | Fail closed |
| Endpoint không tồn tại | 404 | Không chuyển thành 500 |

## Luồng xác thực

**Web login và user principal**

```mermaid
sequenceDiagram
    participant W as Web
    participant K as Keycloak
    participant A as Spring Boot API
    participant R as AccountResolver
    W->>K: Authorization Code + PKCE S256
    K-->>W: Authorization code
    W->>K: Code + code_verifier
    K-->>W: Access token
    W->>A: Bearer JWT
    A->>A: RS256/JWKS + iss/aud/exp/typ/azp
    A->>R: resolve(iss, sub)
    R-->>A: Active(users.id) / Inactive / Unknown / Unavailable
    Note over A: Learner cho user Unknown vào GET /api/v1/me
    A-->>W: Kết quả theo token, trạng thái và endpoint
```

**Refresh và logout**

```mermaid
sequenceDiagram
    participant W as Web
    participant K as Keycloak
    participant A as API
    W->>K: refresh_token grant
    K-->>W: Rotated refresh + access tokens
    W->>K: Logout / revoke refresh token
    Note over W,A: Access JWT cũ có thể còn hiệu lực tới exp
    W->>A: Old access JWT
    A-->>W: Kết quả tùy token, trạng thái user và quyền
```

**Service credentials**

```mermaid
sequenceDiagram
    participant D as Delivery
    participant K as Keycloak
    participant L as Learner
    D->>K: client_credentials scope=accounts:read
    K-->>D: Service JWT aud=nitrogen-learner-internal
    D->>L: Bearer JWT
    L->>L: Signature, issuer, aud, azp, principal, scope
    L-->>D: 2xx / 401 / 403
```

**Ánh xạ UUID**

```mermaid
flowchart LR
    K["Keycloak: iss + sub"] --> O["identity.oauth_accounts"]
    O --> U["identity.users: UUID ổn định"]
    U --> R["AccountResolver: status"]
    R --> P["NitrogenPrincipal"]
    P --> A["Role/scope + AccessPolicy"]
```

## Phương án thay thế và trade-offs

| Phương án | Ưu điểm | Nhược điểm |
|---|---|---|
| Spring Boot tự viết login/JWT | Toàn quyền kiểm soát | Gánh nặng password/session/MFA, tăng attack surface |
| Keycloak sub = users.id | Không cần mapping | Mất tính ổn định UUID/FK, phụ thuộc IdP |
| Chỉ kiểm JWT role/status | Không cần DB/projection | Quyền/tài khoản bị thu hồi chậm đến hết JWT |
| Introspect mỗi request | Thu hồi sớm hơn | Tăng latency và phụ thuộc Keycloak |
| **JWT + state-aware AccountResolver (chọn)** | Xác minh chữ ký độc lập và kiểm trạng thái | Cần projection/cache nhất quán và fail-closed |

## Hệ quả và kiểm chứng
- Thành phần chịu trách nhiệm: `JwtDecoderConfig` (khởi tạo JWT decoder), `NitrogenJwtValidators` (kiểm claims), `NitrogenJwtAuthenticationConverter` (principal và authorities), `AccountResolver` (ánh xạ danh tính và trạng thái), annotation phân quyền (endpoint access).
- Kiểm thử xác thực phải bao phủ user token, service token, token không hợp lệ, token hết hạn và scope không đủ; xác minh trạng thái tài khoản và chính sách quyền bằng integration tests.
- Bảo vệ tính nhất quán của liên kết danh tính qua migration, ràng buộc unique, kiểm thử đồng thời và backfill; áp dụng transactional outbox và projection cho đồng bộ trạng thái.
- `OidcResourceServerTest`, `JwtDecoderConfigTest`, `NitrogenJwtAuthenticationConverterTest` và `AccessPolicyTest` kiểm tầng platform. `MeBootstrapWebIntegrationTest` có case concurrent provisioning và rollback. Các `AccountReplicaTest` kiểm đường read projection và fallback. Xem [chiến lược kiểm thử]({{ '/developer/testing-and-release.html' | relative_url }}).
- Xem lại ADR khi thay đổi Identity Provider, dùng cookie BFF hoặc cần immediate access-token revocation.

## Tham chiếu
- [Authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }})
- [ADR 0004]({{ '/developer/decisions/0004-microservice-split.html' | relative_url }})
- [Hướng dẫn phát triển]({{ '/developer/development-process.html' | relative_url }})
