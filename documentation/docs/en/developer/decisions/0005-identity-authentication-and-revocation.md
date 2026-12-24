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

**Accepted.** These authentication and authorization rules apply to Nitrogen services.

## Context

Nitrogen consists of `learner`, `authoring`, `delivery` and `notification` (ADR 0004). Keycloak owns authentication, while `identity.users.id` must remain a stable business UUID. A valid JWT does not alone prove an account is active or that its permissions have not changed.

## Decision

### Authentication boundaries

- **Keycloak** is the OIDC Provider for credentials, sessions, password resets, MFA and access/refresh tokens. Spring Boot services are OAuth2 Resource Servers; they must not issue access tokens or implement a new password login.
- **Web:** public client `nitrogen-web` uses Authorization Code + **PKCE S256**. Implicit and Resource Owner Password Credentials grants are forbidden. Redirect URIs and allowed origins must be explicitly configured per environment.
- **Service-to-service:** each service calling an internal API has its own confidential client (`authoring-service`, `delivery-service`, `notification-service`) and uses OAuth2 **Client Credentials**, narrow business scopes and target API audiences. Secrets belong in the environment or secret storage, never Git.
- APIs are stateless and accept `Authorization: Bearer` access tokens, not authentication cookies. Introducing a BFF/cookies requires a new CSRF/session review.

### JWT validation contract

| Claim | User access token | Service access token | Enforcement |
|---|---|---|---|
| `iss` | Keycloak realm URL | Same | Exact configured issuer |
| `sub` | Keycloak user ID | Service account ID | Required; distinct from `users.id` |
| `aud` | `nitrogen-api` | `nitrogen-learner-internal` | Audience of target API |
| `azp` | `nitrogen-web` | `<service>-service` | Client allowlist |
| `nitrogen_principal_type` | `user` | `service` | Must match client type |
| `typ` (payload) | `Bearer` | `Bearer` | An ID token cannot call APIs |
| `scope` | Requested OIDC scopes | `accounts:read` when requested | `SCOPE_*` authorities |
| `realm_access.roles` | STUDENT/TEACHER/ADMIN | Not applicable | Known roles mapped to `ROLE_*` |
| `exp`, `nbf` | Expiration required | Expiration required | Reject expiry; maximum 60s clock skew |

- Access-token lifetime is **300 seconds**. Refresh rotation is enabled (`revokeRefreshToken=true`, `refreshTokenMaxReuse=0`). Do not pass refresh tokens to business APIs or log them.
- `JwtDecoderConfig` validates **RS256** signatures against JWKS; `NitrogenJwtValidators` validates issuer, audience, subject, time and token type; `NitrogenJwtAuthenticationConverter` validates `azp`, type and audience. Signature validation alone never authorizes a call.
- **JWKS rotation:** publish new keys before retiring old ones and allow JWKS reload for new `kid`. Fail closed on signature/unknown-key verification failures. Verify key rotation by validating tokens issued before and after a new `kid` is published.

### Identity and principal mapping

- External identity is the pair **(`iss`, `sub`)**, never email alone. Email may change or be unverified; matching emails do not authorize implicit legacy-account linking.
- Learner owns `identity.oauth_accounts` and `identity.users.id`. Identity linking requires issuer-aware uniqueness, proof of account ownership before legacy linking, and migration that preserves existing UUIDs and foreign keys.
- `AccountResolver.resolve(jwt)` maps the pair to `NitrogenPrincipal(userId, issuer, subject, roles)`, returning `Active(userId)`, `Inactive`, `Unknown`, or `Unavailable`. Keycloak `sub` must not be substituted for `users.id` in production.
- Learner uses an authoritative DB resolver; other services need a trusted projection or explicitly designed lookup. `ClaimAccountResolver` is allowed only in **test** behind a flag, never in a deployed environment, local/dev included. Missing authoritative resolution fails closed.
- `/api/v1/me` accesses the caller's profile. New profile provisioning requires `email_verified=true`, uniqueness on (`iss`, `sub`), and atomic writes for users, identity links and outbox events.

### Authorization and revocation

- User principals hold `PRINCIPAL_USER`, `ROLE_*`, `SCOPE_*`; service principals hold `SCOPE_*` only. `@InternalAccountReadEndpoint` requires a **service principal plus SCOPE_accounts:read**; even an ADMIN user token cannot call it.
- Controller annotations express public, authenticated, teacher, admin or internal-service access. Ownership/reviewer policies are applied at the service layer using `AccessPolicy`.
- **Logout/refresh revocation** prevents refresh; an already-issued JWT **may remain valid until `exp`**. No immediate access-token invalidation guarantee is made.
- **Account suspension.** Learner owns account state. Authoring, delivery and notification use a replica fed by account events, with a learner lookup when the entry is missing or older than the configured limit. The default is four minutes and the maximum is five. A lookup failure cannot authorize access based on stale state.
- Role claims may stay stale until JWT expiry. Sensitive permission changes require current state/policy checks or an additional revocation mechanism.

### HTTP error contract

| Scenario | HTTP | Policy |
|---|---|---|
| Missing bearer token | 401 | Unauthenticated |
| Invalid signature, expiry, issuer/audience/type/client/subject | 401 | `invalid_token` |
| Inactive identity, or an unlinked identity outside learner | 401 | Generic error |
| Valid user token for an unlinked identity in learner | Depends on endpoint | Allow `GET /api/v1/me` to create the profile with verified email. Other endpoints that require a provisioned profile return 403. |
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

- Responsibility boundaries: `JwtDecoderConfig` (JWT decoder), `NitrogenJwtValidators` (claim validation), `NitrogenJwtAuthenticationConverter` (principal and authorities), `AccountResolver` (external identity and account status), and authorization annotations (endpoint access).
- Authentication verification should cover user and service tokens, invalid/expired credentials, insufficient scopes, account-state checks and authorization integration tests.
- Identity migration must preserve UUIDs through unique constraints, concurrency tests and backfill; account-state propagation uses transactional outbox and projections.
- Relevant tests: `OidcResourceServerTest`, `JwtDecoderConfigTest`, `NitrogenJwtAuthenticationConverterTest`, `AccessPolicyTest`; identity mapping, concurrency and status revocation need additional integration tests.
- Revisit this ADR for a different IdP, cookie-based BFF, or immediate access-token revocation requirements.

## References

- [Authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }})
- [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }})
- [Development process]({{ '/en/developer/development-process.html' | relative_url }})
