---
layout: default
permalink: /en/developer/security/authentication-and-authorization.html
title: "Authentication and authorization"
last_reviewed: 2026-12-25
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
| No token | 401 ProblemDetail `UNAUTHENTICATED` |
| bad or expired token, wrong `iss`/`aud`/`typ` | 401 ProblemDetail `UNAUTHENTICATED`, `WWW-Authenticate: Bearer error="invalid_token"` |
| invalid principal | 401 ProblemDetail `UNAUTHENTICATED`, `WWW-Authenticate: Bearer error="invalid_token"` |
| `Inactive`, or `Unknown` outside learner | 401 ProblemDetail `UNAUTHENTICATED`, `WWW-Authenticate: Bearer error="invalid_token"` |
| `Unavailable` (account cannot be looked up) | 503 ProblemDetail `SERVICE_UNAVAILABLE` |
| JWKS must be loaded but cannot be | 503 ProblemDetail `SERVICE_UNAVAILABLE` |
| annotation denies | 403 ProblemDetail `ACCESS_DENIED` |
| `AccessPolicy` denies | 403, or 404 if the policy overrides `denied()` |

Learner accepts a valid user token with no linked profile as `NitrogenUnprovisionedPrincipal`. It carries only `PRINCIPAL_UNPROVISIONED`, which allows `GET /api/v1/me`. Other endpoints that require a provisioned user reject it with `403 ACCESS_DENIED`.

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

## Token lifecycle

### Refresh and logout

Access tokens live for 5 minutes (`accessTokenLifespan=300`). The API allows up to 60 seconds of clock skew, so a token stops being accepted at most 6 minutes after it was issued. Refresh tokens go only to Keycloak, never to an API.

| Scenario | Behaviour |
|---|---|
| Successful refresh | Keycloak returns a new access token and a new refresh token; the old refresh token stops working |
| An old refresh token is reused | 400 `invalid_grant`, and the latest refresh token is rejected too: the user must sign in again |
| Logout | The refresh token is rejected; an issued access token can still pass validation until expiry, including the clock-skew allowance |
| No refresh for 30 minutes, or a session older than 10 hours | The session expires and the user must sign in again |

The web client must:

- run only one refresh at a time, including across tabs: two parallel refreshes with the same token end the session;
- on 401 from an API, refresh once and retry; if the refresh returns `invalid_grant`, go to sign-in;
- on 503 from an API, keep the token and retry later without signing the user out;
- on logout, call Keycloak's logout endpoint and discard the access token it holds.

### JWKS cache and key rotation

Each instance caches the JWKS for 5 minutes. An unknown `kid` makes the service reload the JWKS immediately, so a new key works without a restart. JWKS requests time out after 2 seconds to connect and 3 seconds to read.

Planned rotation in the Keycloak Admin Console (**Realm settings → Keys → Providers**):

1. Add an `rsa-generated` provider with a higher priority than the current one. Keycloak signs with the new key and still publishes the old one.
2. Wait at least 10 minutes for every access token signed with the old key to expire. Tokens from both keys are valid during this window.
3. Delete the old provider.

If a key leaks, add a new key and delete the old one immediately. Services may trust the old key for up to 5 more minutes because of the cache; restart them to drop it at once. Users get 401 and need to refresh.

### When Keycloak is unavailable

| Scenario | Result at the API |
|---|---|
| Token signed with a cached key | Signature checks work as usual, for up to 5 minutes after the last JWKS load |
| Expired cache, unknown `kid`, or a service that has just started | 503 `SERVICE_UNAVAILABLE`; the signature check is never skipped |
| Sign-in, refresh, logout | Not possible |
| Keycloak is back | The next request reloads the JWKS; no restart needed |

When authoring, delivery or notification needs a new service token to refresh a missing or stale account entry, a Keycloak outage also prevents that lookup. Readiness does not depend on Keycloak, so instances stay in the load balancer.

Every request with an unknown `kid` causes a JWKS load, and the services do not limit how often, so rate-limit requests at the gateway.

### Tests

- `AccessTokenTest` in all four services (shared suite `AbstractAccessTokenTest`): `iss`, `aud`, expiry, signature, ID tokens, key rotation and JWKS outage.
- `KeycloakTokenLifecycleTest` in `nitrogen-platform`: a real Keycloak with the repo's realm, covering TTL, refresh rotation, logout and key rotation.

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
2. `ClaimAccountResolver`, only when `allow-claim-account-resolver=true` and the profile is `test` (without `local`, `dev`, `staging` or `prod`): reads the UUID from the `user-id-claim` claim.
3. A resolver that always returns `Unavailable`, so missing configuration denies instead of letting requests through.

## Account replica

Authoring, delivery and notification embed the `nitrogen-account-replica` library (`replica` module). Each service recognises the caller from the `replica.known_users` table in its own database, keyed by (`issuer`, `subject`), so it does not call learner on every request.

| Written by | When |
|---|---|
| `core.UserProvisioned`, `core.UserStatusChanged` events | The worker reads queue `<service>.known-users.v1` and writes in the same transaction as `processed_messages` |
| Learner's `GET /internal/v1/accounts/lookup` | The user has no copy, or the copy is older than `nitrogen.replica.max-staleness` (4 minutes by default) |
| Learner's `GET /internal/v1/accounts` | Backfill 10 seconds after web starts, then every 6 hours; a failed run is retried after a minute |

- All three follow one rule: write only when `source_version` is higher, or equal but read from learner later. Late events, duplicates and repeated backfills never overwrite newer state.
- `verified_at` is the last time the state was known to be true at learner. Past the limit the service must ask again, so a locked account is blocked within 5 minutes even if the event is lost or the worker is down.
- If the lookup fails, a user with no entry or a stale `ACTIVE` entry gets `503`. A user already recorded as inactive gets `401`.
- Learner does not know the user: `401`, and nothing is stored. Clients must call `/api/v1/me` first.
- Messages that break the contract go straight to the DLQ; other failures are retried 5 times, 30 seconds apart, through `<service>.known-users.retry.v1`, so other services do not receive them again. In the DLQ, header `x-nitrogen-failed-consumer` names the service that gave up.

### Operations

| Situation | What to do |
|---|---|
| New environment | Create client `<service>-service` as in `nitrogen-realm.json`, set `NITROGEN_LEARNER_*` per service, add the client to learner's `NITROGEN_JWT_SERVICE_CLIENTS` |
| Users get `503` | Look for `Cannot verify account state with learner` in the log; check learner, Keycloak and the client secret |
| Worker is down | Nothing is lost: events wait in the queue and stale state is checked through the API |
| Replica is wrong or empty | Restart web to run the backfill now; repeating it is safe |
| Message in the DLQ | Fix the cause, then run the backfill; the event does not need replaying |

## Authorization

Every endpoint carries exactly one authorization annotation from `vn.nitrogen.platform.security.access`, on the method or on the class. A missing or duplicate annotation, or a direct `@PreAuthorize`, fails `GlobalArchitectureTest`.

| Annotation | No token | No profile yet | STUDENT or no role | TEACHER | ADMIN | Service with `accounts:read` |
|---|---|---|---|---|---|---|
| `@PublicEndpoint` | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| `@ProfileBootstrapEndpoint` | 401 | ✓ | ✓ | ✓ | ✓ | 403 |
| `@AuthenticatedEndpoint` | 401 | 403 | ✓ | ✓ | ✓ | 403 |
| `@TeacherEndpoint` | 401 | 403 | 403 | ✓ | ✓ | 403 |
| `@AdminEndpoint` | 401 | 403 | 403 | 403 | ✓ | 403 |
| `@InternalAccountReadEndpoint` | 401 | 403 | 403 | 403 | 403 | ✓ |

- Keycloak is the only source of roles. `STUDENT`, `TEACHER` and `ADMIN` in the token become `ROLE_*` authorities, and `GET /api/v1/me` returns the same roles. The `identity.user_roles` table is no longer read or written.
- Only learner accepts service tokens and valid user tokens for identities without a profile. In replica services, an unknown identity gets `401` once learner confirms it is unlinked. A failed lookup returns `503`.
- The URL of a `@PublicEndpoint` must be in `nitrogen.security.public-post-endpoints`.

| Service | Endpoint | Group |
|---|---|---|
| Learner | `POST /api/v1/auth/registrations`, `POST /api/v1/auth/email-verifications` | Public |
| Learner | `GET /api/v1/me` | Profile bootstrap |
| Learner | `/api/v1/admin/users/**` | Admin; changes re-check the caller's current role in Keycloak |
| Learner | `GET /internal/v1/accounts`, `GET /internal/v1/accounts/lookup` | Internal account read |
| Delivery | `POST` and `GET /api/v1/practice-attempts`, `GET /api/v1/practice-attempts/{attemptId}` | Authenticated; owner of the attempt only |

Authoring and Notification have no API yet. When adding an endpoint, declare it in the service's `EndpointAuthorizationTest`: the test calls every endpoint as every kind of caller, and fails when an endpoint is not declared.

### Permissions on a record

The service layer loads the record, calls a subclass of `AccessPolicy<T>`, and only then returns data or changes state:

| Caller | `requireRead` | `requireModify` | `requireReview` |
|---|---|---|---|
| Owner | ✓ | ✓ | No, even when assigned |
| Assigned reviewer who still has `TEACHER` or `ADMIN` | ✓ | No | ✓ |
| Any other `ADMIN` | ✓ | No | No |
| Anyone else | No | No | No |

Override `reviewersOf` for a resource that is reviewed. For private data, narrow `canRead` and override `denied()` to return 404: only the owner can read a practice attempt, and `ADMIN` gets 404 too.

Get the caller with `@AuthenticationPrincipal NitrogenPrincipal` in controllers, or `AuthenticatedUser.principal(...)` / `AuthenticatedUser.id(...)` elsewhere. Never take the user id from the body or path.

## Configuration

`nitrogen.security.jwt.issuer-uri` enables the JWT resource server. The `local` profile supplies the Keycloak issuer and JWKS URLs for host runs. Compose overrides the JWKS URL so containers can reach Keycloak directly.

| Property `nitrogen.security.jwt.*` | Environment variable | Default |
|---|---|---|
| `issuer-uri` | `NITROGEN_JWT_ISSUER_URI` | Local `http://localhost:8180/realms/nitrogen`. Required in dev/prod. |
| `jwk-set-uri` | `NITROGEN_JWT_JWK_SET_URI` | Local issuer URL plus `/protocol/openid-connect/certs` on the host, or `http://keycloak:8080/realms/nitrogen/protocol/openid-connect/certs` in Compose. Required in dev/prod. |
| `audience` | `NITROGEN_JWT_AUDIENCE` | `nitrogen-api` |
| `token-type` | YAML | `Bearer` checks the payload `typ`. An empty value disables that check. |
| `user-clients` | `NITROGEN_JWT_USER_CLIENTS` | `nitrogen-web` |
| `service-clients` | `NITROGEN_JWT_SERVICE_CLIENTS` | `authoring-service`, `delivery-service`, `notification-service` |
| `service-audiences` | service YAML | empty; learner: `nitrogen-learner-internal` |
| `allow-unprovisioned-users` | service YAML | `false`, enabled in learner |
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
| `authoring-service`, `delivery-service`, `notification-service` | Confidential, client credentials | Service tokens, `aud=nitrogen-learner-internal`, scope `accounts:read` |

## Login policy

Keycloak validates passwords, temporarily locks accounts and records login events; services do not implement login. The configuration lives in `infra/keycloak/realms/nitrogen-realm.json`.

### Passwords

| Rule | Value |
|---|---|
| Length | 12–128 characters |
| Must not equal | Username, email |
| Denylist | `infra/keycloak/password-blacklists/common-passwords.txt`, case-insensitive |

Uppercase letters, digits and special characters are not required. The policy applies only when a password is set or changed; existing passwords keep working until the next change.

### Temporary lockout

| Situation | Result |
|---|---|
| 5 failures | Locked for 5 minutes |
| 10 failures | Locked for 10 minutes |
| 15 or more failures | Locked for 15 minutes (maximum) |
| 2 failures less than 1 second apart | Locked for 1 minute, even below 5 failures |
| 12 hours without a new failure | Counter resets to 0 |

A locked account cannot start a new session even with the correct password. A wrong password, an unknown account and a locked account all return the same message, so account state is not disclosed. This lockout does not change `identity.users.status`; `DISABLED` is a separate business-level lock.

### Unlocking

An account unlocks by itself when the lock expires. To unlock it earlier, open the Admin Console → realm `nitrogen` → **Users** → select the user → turn off **Temporarily locked**. Alternatively, use `kcadm`:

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

### Login events

Events are kept in the Keycloak database for 30 days and written to the container log:

| Event | Log level |
|---|---|
| `LOGIN` | INFO, through `KC_SPI_EVENTS_LISTENER__JBOSS_LOGGING__SUCCESS_LEVEL=info` |
| `LOGIN_ERROR` | WARN; a locked account has `error="user_temporarily_disabled"` |
| `USER_DISABLED_BY_TEMPORARY_LOCKOUT` | INFO |

Events contain no passwords. The `username` field records exactly what the user typed, so it can contain an email address; mask it before shipping logs to a central system.

### Applying to a running realm

Import does not overwrite an existing realm. Mount the `password-blacklists` directory and restart Keycloak **first**, because the policy must be able to read the file. Then review the differences before applying them:

```bash
docker compose --env-file .env.local -f compose.local.yml up -d keycloak

export KEYCLOAK_ADMIN_USERNAME=... KEYCLOAK_ADMIN_PASSWORD=...
scripts/keycloak-apply.py
scripts/keycloak-apply.py --apply
```

`keycloak-apply.py` syncs every security setting in the realm file, not only the login policy, so read the differences carefully before adding `--apply`.

### Verification

```bash
./scripts/verify-keycloak-login-policy.sh
```

The script runs against a throwaway Keycloak container, requires Docker and Python 3, and does not touch local data.

See also [Identity]({{ '/en/developer/services/identity.html' | relative_url }}) and [REST conventions]({{ '/en/developer/guidelines/rest-api-conventions.html' | relative_url }}).
