---
layout: default
permalink: /en/developer/security/authentication-and-authorization.html
title: "Authentication and authorization"
last_reviewed: 2026-12-21
lang: en
ref: developer/security/authentication-and-authorization
---

# Authentication and authorization

Keycloak issues tokens using OIDC. Each configured resource server validates JWT signatures with JWKS and applies principal-type, role, scope, and resource-ownership policies.

## User request

```mermaid
sequenceDiagram
    participant C as Client
    participant D as JwtDecoder
    participant V as Converter
    participant R as AccountResolver
    participant E as Endpoint
    C->>D: Bearer JWT
    Note over D: Validate JWT
    D->>V: Valid Jwt
    Note over V: Classify principal
    V->>R: resolve(iss, sub)
    R-->>V: Active(userId)
    V->>E: Principal + roles
    Note over E: Check permissions
    E-->>C: 2xx
```

| Scenario | Result |
|---|---|
| No token | 401, no body |
| bad or expired token, wrong `iss`/`aud`/`typ` | 401 `invalid_token` |
| invalid principal | 401 `invalid_token` |
| `Inactive` or `Unknown` | 401 `invalid_token` |
| `Unavailable` (account cannot be looked up) | 503, no body |
| annotation denies | 403 ProblemDetail `ACCESS_DENIED` |
| `AccessPolicy` denies | 403, or 404 if the policy overrides `denied()` |

## Service-to-service authentication

```mermaid
sequenceDiagram
    participant D as Delivery
    participant K as Keycloak
    participant L as Learner
    D->>K: client_credentials
    K-->>D: JWT · aud=nitrogen-learner-internal
    Note over D,L: Internal API requires service principal and accounts:read
    D->>L: Bearer JWT · accounts:read
    L-->>D: Expected lookup result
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

1. A service-provided `AccountResolver` backed by authoritative account state: the owning database or a synchronized projection.
2. `ClaimAccountResolver`, only when `allow-claim-account-resolver=true` and the profile is `local`, `dev` or `test` (without `staging` or `prod`): reads the UUID from the `user-id-claim` claim.
3. A resolver that always returns `Unavailable`, so missing configuration denies instead of letting requests through.

## Authorization

When reviewing endpoints, assign one applicable authorization annotation from `vn.nitrogen.platform.security.access`:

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

Resource Servers are enabled when `nitrogen.security.jwt.issuer-uri` and JWKS are configured. Local/test environments can supply these through environment variables or Docker Compose; never use claim-based account resolution in staging/production.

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

Start Keycloak:

```bash
docker compose -f compose.local.yml --env-file .env.local \
  up -d keycloak
```

Keycloak runs at [http://localhost:8180](http://localhost:8180), uses `keycloak_db`, and imports the realm from `infra/keycloak/realms/nitrogen-realm.json`.

| Client | Type | Used for |
|---|---|---|
| `nitrogen-web` | Public, Authorization Code + PKCE | User tokens, `aud=nitrogen-api` |
| `delivery-service` | Confidential, client credentials | Service tokens, `aud=nitrogen-learner-internal`, scope `accounts:read` |

See also [Identity]({{ '/en/developer/services/identity.html' | relative_url }}) and [REST conventions]({{ '/en/developer/guidelines/rest-api-conventions.html' | relative_url }}).
