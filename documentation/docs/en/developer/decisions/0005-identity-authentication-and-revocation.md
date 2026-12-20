---
layout: default
permalink: /en/developer/decisions/0005-identity-authentication-and-revocation.html
title: "0005 Identity authentication and revocation"
lang: en
ref: developer/decisions/0005-identity-authentication-and-revocation
last_reviewed: 2026-12-21
---

# 0005 Identity authentication and revocation

## Status

**Accepted** — NIT-195. These are target architectural decisions, not a claim that all dependent features are implemented.

## Context

Nitrogen consists of `learner`, `authoring`, `delivery` and `notification` (ADR 0004). Keycloak owns authentication, while `identity.users.id` must remain a stable business UUID. A valid JWT does not alone prove an account is active or that its permissions have not changed.

## Decision

### Authentication boundaries

- **Keycloak** is the OIDC Provider for credentials, sessions, password resets, MFA and access/refresh tokens. Spring Boot services are OAuth2 Resource Servers; they must not issue access tokens or implement a new password login.
- **Web:** public client `nitrogen-web` uses Authorization Code + **PKCE S256**. Implicit and Resource Owner Password Credentials grants are forbidden. Redirect URIs and allowed origins must be explicitly configured per environment.
- **Service-to-service:** confidential `delivery-service` uses OAuth2 **Client Credentials**, narrow business scopes and target API audiences. Secrets belong in the environment or secret storage, never Git.
- APIs are stateless and accept `Authorization: Bearer` access tokens, not authentication cookies. Introducing a BFF/cookies requires a new CSRF/session review.

### JWT validation contract

| Claim | User access token | Service access token | Enforcement |
|---|---|---|---|
| `iss` | Keycloak realm URL | Same | Exact configured issuer |
| `sub` | Keycloak user ID | Service account ID | Required; distinct from `users.id` |
| `aud` | `nitrogen-api` | `nitrogen-learner-internal` | Audience of target API |
| `azp` | `nitrogen-web` | `delivery-service` | Client allowlist |
| `nitrogen_principal_type` | `user` | `service` | Must match client type |
| `typ` (payload) | `Bearer` | `Bearer` | An ID token cannot call APIs |
| `scope` | Requested OIDC scopes | `accounts:read` when requested | `SCOPE_*` authorities |
| `realm_access.roles` | STUDENT/TEACHER/ADMIN | Not applicable | Known roles mapped to `ROLE_*` |
| `exp`, `nbf` | Expiration required | Expiration required | Reject expiry; maximum 60s clock skew |

- Access-token lifetime is **300 seconds**. Refresh rotation is enabled (`revokeRefreshToken=true`, `refreshTokenMaxReuse=0`). Do not pass refresh tokens to business APIs or log them.
- `JwtDecoderConfig` validates **RS256** signatures against JWKS; `NitrogenJwtValidators` validates issuer, audience, subject, time and token type; `NitrogenJwtAuthenticationConverter` validates `azp`, type and audience. Signature validation alone never authorizes a call.
- **JWKS rotation:** publish new keys before retiring old ones and allow JWKS reload for new `kid`. Fail closed on signature/unknown-key verification failures. Rotation drill is tracked by NIT-26.

### Identity and principal mapping

- External identity is the pair **(`iss`, `sub`)**, never email alone. Email may change or be unverified; matching emails do not authorize implicit legacy-account linking.
- Learner owns `identity.oauth_accounts` and `identity.users.id`. NIT-197 adds issuer-aware uniqueness, proof-of-ownership linking, batch backfill, and preservation of existing business UUIDs and foreign keys.
- `AccountResolver.resolve(jwt)` maps the pair to `NitrogenPrincipal(userId, issuer, subject, roles)`, returning `Active(userId)`, `Inactive`, `Unknown`, or `Unavailable`. Keycloak `sub` must not be substituted for `users.id` in production.
- Learner uses an authoritative DB resolver; other services need a trusted projection or explicitly designed lookup. `ClaimAccountResolver` is allowed only in **local/dev/test** behind a flag, never staging/prod. Missing authoritative resolution fails closed.
- `/api/v1/me` and JIT provisioning are NIT-198/NIT-177: new profiles require `email_verified=true`, unique (`iss`, `sub`) and atomic user/link/outbox writes.

### Authorization and revocation

- User principals hold `PRINCIPAL_USER`, `ROLE_*`, `SCOPE_*`; service principals hold `SCOPE_*` only. `@InternalAccountReadEndpoint` requires a **service principal plus SCOPE_accounts:read**; even an ADMIN user token cannot call it.
- Controller annotations express public, authenticated, teacher, admin or internal-service access. Ownership/reviewer policies are applied at the service layer using `AccessPolicy`.
- **Logout/refresh revocation** prevents refresh; an already-issued JWT **may remain valid until `exp`**. No immediate access-token invalidation guarantee is made.
- **Account suspension:** Learner owns authoritative account state. Outbox events and status projections inform other services' `AccountResolver` implementations. Define a maximum projection/cache staleness and invalidate on events. If reliable state is unavailable, fail closed.
- Role claims may stay stale until JWT expiry. Sensitive permission changes require current state/policy checks or an additional revocation mechanism.

### HTTP error contract

| Scenario | HTTP | Policy |
|---|---|---|
| Missing bearer token | 401 | Unauthenticated |
| Invalid signature, expiry, issuer/audience/type/client/subject | 401 | `invalid_token` |
| Unknown or inactive identity mapping | 401 | Generic message; no account enumeration |
| Missing scope/role/ownership | 403 | `ACCESS_DENIED`; ownership rules may return 404 to hide resources |
| Authoritative account status unavailable | 503 | Fail closed |
| Unmapped endpoint | 404 | Do not translate to 500 |

## Required flows

**Web PKCE login and user principal**

```mermaid
sequenceDiagram
    participant W as Web
    participant K as Keycloak
    participant A as Spring Boot API
    participant R as AccountResolver
    W->>K: Authorization Code + PKCE S256
    K-->>W: Authorization code
    W->>K: Code + verifier
    K-->>W: Access token
    W->>A: Bearer JWT
    A->>A: RS256/JWKS + iss/aud/exp/typ/azp
    A->>R: resolve(iss, sub)
    R-->>A: Active(users.id) / Inactive / Unknown / Unavailable
    A-->>W: 2xx / 401 / 403 / 503
```

**Refresh and logout**

```mermaid
sequenceDiagram
    participant W as Web
    participant K as Keycloak
    participant A as API
    W->>K: refresh_token grant
    K-->>W: Rotated refresh + access tokens
    W->>K: Logout / revoke refresh token
    Note over W,A: Prior access JWT may remain valid until exp
    W->>A: Prior access JWT
    A-->>W: Depends on token validity, account state and policy
```

**Client credentials**

```mermaid
sequenceDiagram
    participant D as Delivery
    participant K as Keycloak
    participant L as Learner
    D->>K: client_credentials scope=accounts:read
    K-->>D: Service JWT aud=nitrogen-learner-internal
    D->>L: Bearer JWT
    L->>L: Verify signature, issuer, aud, azp, principal, scope
    L-->>D: 2xx / 401 / 403
```

**Business UUID resolution**

```mermaid
flowchart LR
    K["Keycloak: iss + sub"] --> O["identity.oauth_accounts"]
    O --> U["identity.users: stable UUID"]
    U --> R["AccountResolver: status"]
    R --> P["NitrogenPrincipal"]
    P --> A["Roles/scopes + AccessPolicy"]
```

## Alternatives and trade-offs

| Approach | Benefit | Trade-off |
|---|---|---|
| Implement login/JWT inside Spring Boot | Total control | Larger password/session/MFA attack surface |
| Set `users.id` to Keycloak `sub` | No resolution needed | Breaks UUID/FK stability and couples business identity to provider |
| Trust JWT roles/account state exclusively | No lookup | Revocation only after token expiry |
| Introspect each request | Faster revocation | Latency and centralized Keycloak dependency |
| **JWT + state-aware AccountResolver (chosen)** | Offline signature validation and account-state checks | Requires bounded projection freshness and fail-closed behavior |

## Consequences and verification

- Existing building blocks: `JwtDecoderConfig`, `NitrogenJwtValidators`, `NitrogenJwtAuthenticationConverter`, `AccountResolver`, endpoint annotations.
- NIT-175 local evidence: user JWT via PKCE → Delivery 200; service JWT with `accounts:read` → Learner test endpoint 200; missing/invalid/expired tokens → 401 (reported by developer). This does **not** prove production account resolvers, staging or all-four-service authorization are complete.
- NIT-197 implements identity migration; NIT-177/NIT-198 implement `/me` and provisioning; NIT-178 implements internal account lookup/projections; NIT-26 covers JWKS rotation drills.
- Relevant tests: `OidcResourceServerTest`, `JwtDecoderConfigTest`, `NitrogenJwtAuthenticationConverterTest`, `AccessPolicyTest`; identity mapping, concurrency and status revocation need additional integration tests.
- Revisit this ADR for a different IdP, cookie-based BFF, or immediate access-token revocation requirements.

## References

- [Authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }})
- [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }})
- [NIT-195](https://nitrogenv2.atlassian.net/browse/NIT-195), [NIT-197](https://nitrogenv2.atlassian.net/browse/NIT-197), [NIT-177](https://nitrogenv2.atlassian.net/browse/NIT-177)
