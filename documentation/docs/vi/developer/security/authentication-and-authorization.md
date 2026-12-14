---
permalink: /developer/security/authentication-and-authorization.html
layout: default
title: "Authentication và authorization"
last_reviewed: 2026-12-15
lang: vi
ref: developer/security/authentication-and-authorization
---

# Authentication và authorization

Keycloak phát access token; mỗi service là một OAuth 2.0 resource server, tự kiểm JWT bằng JWKS đã cache và không gọi Keycloak ở từng request. Code nằm trong `libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/security/`.

## Request của người dùng

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant D as JwtDecoder
    participant V as Converter
    participant R as AccountResolver
    participant E as Endpoint
    C->>D: Authorization: Bearer token
    D->>D: Kiểm chữ ký, iss, aud, exp, typ
    D->>V: Jwt hợp lệ
    V->>V: Phân loại principal (nitrogen_principal_type, azp)
    V->>R: resolve(iss, sub)
    R-->>V: Active(userId)
    V->>E: NitrogenPrincipal(userId, roles)
    E->>E: @PreAuthorize, rồi AccessPolicy
    E-->>C: 2xx
```

| Dừng ở bước | Kết quả |
|---|---|
| Không có token | 401, không body |
| 2: token sai, hết hạn, sai `iss`/`aud`/`typ` | 401 `invalid_token` |
| 4: principal không hợp lệ | 401 `invalid_token` |
| 6: `Inactive` hoặc `Unknown` | 401 `invalid_token` |
| 6: `Unavailable` (không tra được tài khoản) | 503, không body |
| 8: annotation từ chối | 403 ProblemDetail `ACCESS_DENIED` |
| 8: `AccessPolicy` từ chối | 403, hoặc 404 nếu policy ghi đè `denied()` |

## Service gọi service

```mermaid
sequenceDiagram
    participant S as delivery
    participant K as Keycloak
    participant L as learner
    S->>K: client_credentials (delivery-service)
    K-->>S: token: principal service, aud nitrogen-learner-internal, scope accounts:read
    S->>L: Gọi API nội bộ + Bearer token
    L->>L: Kiểm token, NitrogenServicePrincipal, @InternalAccountReadEndpoint
    L-->>S: 200
```

Token service không đi qua `AccountResolver` và chỉ có authority `SCOPE_*`.

## Phân loại principal

`NitrogenJwtAuthenticationConverter` nhận một token khi cả ba điều kiện khớp; còn lại trả 401.

| Loại | `nitrogen_principal_type` | `azp` thuộc | `aud` chứa | Kết quả |
|---|---|---|---|---|
| Người dùng | `user` | `user-clients` | `audience` | `NitrogenPrincipal`; authority `ROLE_*`, `SCOPE_*`, `PRINCIPAL_USER` |
| Service | `service` | `service-clients` | một giá trị của `service-audiences` | `NitrogenServicePrincipal`; authority `SCOPE_*` |

Role đọc từ `realm_access.roles` và claim `roles`, chỉ giữ `STUDENT`, `TEACHER`, `ADMIN`.

## AccountResolver

`AccountResolver.resolve(jwt)` trả `Active(userId)`, `Inactive`, `Unknown` hoặc `Unavailable`. `JwtDecoderConfig` chọn resolver theo thứ tự:

1. Bean `AccountResolver` của service (learner tra database, service khác tra projection tài khoản).
2. `ClaimAccountResolver`, chỉ khi `allow-claim-account-resolver=true` và profile là `local`, `dev` hoặc `test`: đọc UUID từ claim `user-id-claim`.
3. Resolver luôn trả `Unavailable`, để thiếu cấu hình thì từ chối chứ không cho qua.

## Phân quyền

Mỗi endpoint gắn đúng một annotation trong `vn.nitrogen.platform.security.access`:

| Annotation | Ai gọi được |
|---|---|
| `@PublicEndpoint` | Mọi người; URL phải có trong `nitrogen.security.public-post-endpoints` |
| `@AuthenticatedEndpoint` | Người dùng đã đăng nhập |
| `@TeacherEndpoint` | `TEACHER`, `ADMIN` |
| `@AdminEndpoint` | `ADMIN` |
| `@InternalAccountReadEndpoint` | Service có scope `accounts:read` |

Quyền trên bản ghi kiểm ở service layer bằng lớp con của `AccessPolicy<T>`: mặc định chủ sở hữu đọc và sửa, `ADMIN` chỉ đọc.

Lấy người gọi bằng `@AuthenticationPrincipal NitrogenPrincipal` trong controller, hoặc `AuthenticatedUser.principal(...)` / `AuthenticatedUser.id(...)` ở chỗ khác. Không lấy user id từ body hay path.

## Cấu hình

Resource server chỉ bật khi có `nitrogen.security.jwt.issuer-uri` (profile `dev`, `prod`). Profile `local` và `test` không khai báo nên mọi API nghiệp vụ trả 401.

| Thuộc tính `nitrogen.security.jwt.*` | Biến môi trường | Mặc định |
|---|---|---|
| `issuer-uri` | `NITROGEN_JWT_ISSUER_URI` | bắt buộc |
| `jwk-set-uri` | `NITROGEN_JWT_JWK_SET_URI` | bắt buộc |
| `audience` | `NITROGEN_JWT_AUDIENCE` | `nitrogen-api` |
| `token-type` | `NITROGEN_JWT_TOKEN_TYPE` | `Bearer` |
| `user-clients` | `NITROGEN_JWT_USER_CLIENTS` | `nitrogen-web` |
| `service-clients` | `NITROGEN_JWT_SERVICE_CLIENTS` | `delivery-service` |
| `service-audiences` | YAML của service | rỗng; learner: `nitrogen-learner-internal` |
| `user-id-claim`, `allow-claim-account-resolver` | YAML | `sub`, `false` |

Session `STATELESS`, CSRF tắt vì chỉ dùng header `Authorization: Bearer`. Health, info, prometheus và Swagger mở công khai.

## Keycloak local

`docker compose -f compose.local.yml --env-file .env.local up -d keycloak` chạy Keycloak ở http://localhost:8180 với database `keycloak_db`, nạp realm từ `infra/keycloak/realms/nitrogen-realm.json`:

| Client | Loại | Dùng cho |
|---|---|---|
| `nitrogen-web` | Public, Authorization Code + PKCE | Token người dùng, `aud=nitrogen-api` |
| `delivery-service` | Confidential, client credentials | Token service, `aud=nitrogen-learner-internal`, scope `accounts:read` |

Xem thêm [Identity]({{ '/developer/services/identity.html' | relative_url }}) và [REST conventions]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}).
