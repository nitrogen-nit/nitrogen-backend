---
permalink: /developer/security/authentication-and-authorization.html
layout: default
title: "Authentication và authorization"
last_reviewed: 2026-12-21
lang: vi
ref: developer/security/authentication-and-authorization
---

# Authentication và authorization

Keycloak cấp access token qua OIDC. Mỗi API bật Resource Server bằng issuer và JWKS để xác minh JWT, sau đó kiểm tra principal, role, scope và quyền sở hữu tài nguyên.

## Request của người dùng

```mermaid
sequenceDiagram
    participant C as Client
    participant D as JwtDecoder
    participant V as Converter
    participant R as AccountResolver
    participant E as Endpoint
    C->>D: Bearer JWT
    Note over D: Xác minh JWT
    D->>V: Jwt hợp lệ
    Note over V: Xác định loại principal
    V->>R: resolve(iss, sub)
    R-->>V: Active(userId)
    V->>E: Principal + quyền
    Note over E: Kiểm quyền
    E-->>C: 2xx
```

| Trường hợp | Kết quả |
|---|---|
| Không có token | 401, không body |
| token sai, hết hạn, sai `iss`/`aud`/`typ` | 401 `invalid_token` |
| principal không hợp lệ | 401 `invalid_token` |
| `Inactive` hoặc `Unknown` | 401 `invalid_token` |
| `Unavailable` (không tra được tài khoản) | 503, không body |
| annotation từ chối | 403 ProblemDetail `ACCESS_DENIED` |
| `AccessPolicy` từ chối | 403, hoặc 404 nếu policy ghi đè `denied()` |

## Xác thực giữa các service

```mermaid
sequenceDiagram
    participant D as Delivery
    participant K as Keycloak
    participant L as Learner
    D->>K: client_credentials
    K-->>D: JWT · aud=nitrogen-learner-internal
    Note over D,L: Nội bộ yêu cầu principal service và scope accounts:read
    D->>L: Bearer JWT · accounts:read
    L-->>D: Kết quả API hoặc 401/403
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

1. Bean `AccountResolver` do service cung cấp; sử dụng nguồn trạng thái người dùng có thẩm quyền (database sở hữu hoặc projection được đồng bộ).
2. `ClaimAccountResolver`, chỉ khi `allow-claim-account-resolver=true` và profile là `local`, `dev` hoặc `test` (không kèm `staging` hoặc `prod`): đọc UUID từ claim `user-id-claim`.
3. Resolver luôn trả `Unavailable`, để thiếu cấu hình thì từ chối chứ không cho qua.

## Phân quyền

Khi rà soát endpoint, gắn một annotation quyền phù hợp trong `vn.nitrogen.platform.security.access`:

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

Resource Server được bật khi cấu hình `nitrogen.security.jwt.issuer-uri` và JWKS hợp lệ. Các môi trường local/test có thể cung cấp cấu hình qua biến môi trường hoặc Docker Compose; không dùng resolver dựa trên claim trong staging/production.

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

Khởi động Keycloak:

```bash
docker compose -f compose.local.yml --env-file .env.local \
  up -d keycloak
```

Keycloak chạy ở [http://localhost:8180](http://localhost:8180), dùng database `keycloak_db` và nạp realm từ `infra/keycloak/realms/nitrogen-realm.json`.

| Client | Loại | Dùng cho |
|---|---|---|
| `nitrogen-web` | Public, Authorization Code + PKCE | Token người dùng, `aud=nitrogen-api` |
| `delivery-service` | Confidential, client credentials | Token service, `aud=nitrogen-learner-internal`, scope `accounts:read` |

Xem thêm [Identity]({{ '/developer/services/identity.html' | relative_url }}) và [REST conventions]({{ '/developer/guidelines/rest-api-conventions.html' | relative_url }}).
