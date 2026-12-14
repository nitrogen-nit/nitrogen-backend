---
layout: default
permalink: /en/developer/security/authentication-and-authorization.html
title: "Authentication and authorization"
last_reviewed: 2026-12-15
lang: en
ref: developer/security/authentication-and-authorization
---

# Authentication and authorization

Keycloak issues access tokens; each service is an OAuth 2.0 resource server that validates JWTs against a cached JWKS and does not call Keycloak per request. The code lives in `libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/security/`.

## User request

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant D as JwtDecoder
    participant V as Converter
    participant R as AccountResolver
    participant E as Endpoint
    C->>D: Authorization: Bearer token
    D->>D: Check signature, iss, aud, exp, typ
    D->>V: Valid Jwt
    V->>V: Classify principal (nitrogen_principal_type, azp)
    V->>R: resolve(iss, sub)
    R-->>V: Active(userId)
    V->>E: NitrogenPrincipal(userId, roles)
    E->>E: @PreAuthorize, then AccessPolicy
    E-->>C: 2xx
```

| Stops at step | Result |
|---|---|
| No token | 401, no body |
| 2: bad or expired token, wrong `iss`/`aud`/`typ` | 401 `invalid_token` |
| 4: invalid principal | 401 `invalid_token` |
| 6: `Inactive` or `Unknown` | 401 `invalid_token` |
| 6: `Unavailable` (account cannot be looked up) | 503, no body |
| 8: annotation denies | 403 ProblemDetail `ACCESS_DENIED` |
| 8: `AccessPolicy` denies | 403, or 404 if the policy overrides `denied()` |

## Service-to-service call

```mermaid
sequenceDiagram
    participant S as delivery
    participant K as Keycloak
    participant L as learner
    S->>K: client_credentials (delivery-service)
    K-->>S: token: service principal, aud nitrogen-learner-internal, scope accounts:read
    S->>L: Call internal API + Bearer token
    L->>L: Validate token, NitrogenServicePrincipal, @InternalAccountReadEndpoint
    L-->>S: 200
```

Service tokens skip `AccountResolver` and carry only `SCOPE_*` authorities.

## Principal classification

`NitrogenJwtAuthenticationConverter` accepts a token when all three conditions match; anything else gets 401.

| Kind | `nitrogen_principal_type` | `azp` in | `aud` contains | Result |
|---|---|---|---|---|
| User | `user` | `user-clients` | `audience` | `NitrogenPrincipal`; authorities `ROLE_*`, `SCOPE_*`, `PRINCIPAL_USER` |
| Service | `service` | `service-clients` | one of `service-audiences` | `NitrogenServicePrincipal`; authorities `SCOPE_*` |

Roles come from `realm_access.roles` and a `roles` claim, keeping only `STUDENT`, `TEACHER`, `ADMIN`.

## AccountResolver

`AccountResolver.resolve(jwt)` returns `Active(userId)`, `Inactive`, `Unknown` or `Unavailable`. `JwtDecoderConfig` picks the resolver in this order:

1. The service's `AccountResolver` bean (learner reads its database, other services read their account projection).
2. `ClaimAccountResolver`, only when `allow-claim-account-resolver=true` and the profile is `local`, `dev` or `test`: reads the UUID from the `user-id-claim` claim.
3. A resolver that always returns `Unavailable`, so missing configuration denies instead of letting requests through.

## Authorization

Every endpoint carries exactly one annotation from `vn.nitrogen.platform.security.access`:

| Annotation | Who can call |
|---|---|
| `@PublicEndpoint` | Anyone; the URL must be in `nitrogen.security.public-post-endpoints` |
| `@AuthenticatedEndpoint` | Signed-in users |
| `@TeacherEndpoint` | `TEACHER`, `ADMIN` |
| `@AdminEndpoint` | `ADMIN` |
| `@InternalAccountReadEndpoint` | Services with scope `accounts:read` |

Per-record permissions are checked in the service layer by a subclass of `AccessPolicy<T>`: by default the owner may read and modify, and `ADMIN` may only read.

Get the caller with `@AuthenticationPrincipal NitrogenPrincipal` in controllers, or `AuthenticatedUser.principal(...)` / `AuthenticatedUser.id(...)` elsewhere. Never take the user id from the body or path.

## Configuration

The resource server is enabled only when `nitrogen.security.jwt.issuer-uri` is set (profiles `dev`, `prod`). The `local` and `test` profiles do not set it, so every business API returns 401.

| Property `nitrogen.security.jwt.*` | Environment variable | Default |
|---|---|---|
| `issuer-uri` | `NITROGEN_JWT_ISSUER_URI` | required |
| `jwk-set-uri` | `NITROGEN_JWT_JWK_SET_URI` | required |
| `audience` | `NITROGEN_JWT_AUDIENCE` | `nitrogen-api` |
| `token-type` | `NITROGEN_JWT_TOKEN_TYPE` | `Bearer` |
| `user-clients` | `NITROGEN_JWT_USER_CLIENTS` | `nitrogen-web` |
| `service-clients` | `NITROGEN_JWT_SERVICE_CLIENTS` | `delivery-service` |
| `service-audiences` | service YAML | empty; learner: `nitrogen-learner-internal` |
| `user-id-claim`, `allow-claim-account-resolver` | YAML | `sub`, `false` |

Sessions are `STATELESS` and CSRF is disabled because only the `Authorization: Bearer` header is used. Health, info, prometheus and Swagger are public.

## Local Keycloak

`docker compose -f compose.local.yml --env-file .env.local up -d keycloak` runs Keycloak at http://localhost:8180 on database `keycloak_db` and imports the realm from `infra/keycloak/realms/nitrogen-realm.json`:

| Client | Type | Used for |
|---|---|---|
| `nitrogen-web` | Public, Authorization Code + PKCE | User tokens, `aud=nitrogen-api` |
| `delivery-service` | Confidential, client credentials | Service tokens, `aud=nitrogen-learner-internal`, scope `accounts:read` |

See also [Identity]({{ '/en/developer/services/identity.html' | relative_url }}) and [REST conventions]({{ '/en/developer/guidelines/rest-api-conventions.html' | relative_url }}).
