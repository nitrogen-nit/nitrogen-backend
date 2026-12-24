---
permalink: /en/developer/services/identity.html
layout: default
title: "Identity: accounts and registration"
last_reviewed: 2026-12-25
lang: en
ref: developer/services/identity
---

# Identity: accounts and registration

The `identity` module belongs to learner and holds user accounts (`identity.users`) and their links to identity providers. Keycloak handles sign-in, refresh tokens, sign-out and password reset; other services do not read this database and get the user id through `AccountResolver` (see [authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }})).

## Registration and email verification

Learner exposes `POST /api/v1/auth/registrations` and `POST /api/v1/auth/email-verifications` for its native registration flow. For Keycloak sign-in, create and verify the user in Keycloak, then call `GET /api/v1/me`.

```mermaid
sequenceDiagram
    participant C as Client
    participant R as Registration
    participant DB as learner_db
    participant V as Verification
    C->>R: email, password, displayName
    Note over R: Hash password
    R->>DB: Save user + outbox
    R-->>C: 202 VERIFICATION_PENDING
    C->>V: token from the email
    V->>DB: Validate token
    V->>DB: Verify email
    V-->>C: 204
```

- An existing email gets exactly the same 202 response (no email is revealed as registered) and records the `REGISTRATION_DUPLICATE_EMAIL` security event.
- A wrong, used or expired token returns `400 EMAIL_VERIFICATION_TOKEN_INVALID`.
- Only the SHA-256 of the token is stored; the raw token travels in the `identity.EmailVerificationRequested` event. TTL: `nitrogen.identity.email-verification.ttl` (default `PT24H`).
- The event is written to the outbox; no consumer under `services/` sends an email from it.

## Creating a profile from Keycloak

`GET /api/v1/me` returns the caller's profile. Clients call it after sign-in, before any other API.

- The caller is identified by the token's (`iss`, `sub`), never by email.
- The first call requires a non-blank `email` claim and `email_verified=true`. If either check fails, learner returns `403 EMAIL_NOT_VERIFIED`. The user, the `oauth_accounts` link, the audit record and the outbox event are written in one transaction.
- Later calls only read. Concurrent or retried requests get the same profile and emit no further event.
- An email that belongs to another account returns `409 ACCOUNT_LINK_REQUIRED`; accounts are never merged by email.
- The `core.UserProvisioned` event (routing key `core.user.provisioned`) follows the `core.user-provisioned.v1` contract and carries no email or token.

## Account administration {#admin-accounts}

`/api/v1/admin/users/**` lets an ADMIN search accounts, lock and unlock them, and grant or revoke `TEACHER` and `ADMIN`. The contract is in `contracts/openapi/nitrogen-api.yaml`. The public gateway has no route to it.

- **Current permission.** Every change checks that the caller is active in learner and has `ADMIN` in Keycloak now, not only in the token. If Keycloak cannot answer, the change is refused with 503.
- **Last administrator.** Changes run one at a time through a lease in `identity.admin_lease`, and administrators cannot lock themselves or remove their own `ADMIN` role (`409 ADMIN_SELF_CHANGE`). So at least one administrator always remains.
- **Lock.** The status, audit record, `core.UserStatusChanged` event and Keycloak sync request are saved in one transaction. Learner rejects the user at once; other services do so when the event arrives, or within five minutes. `KeycloakSyncJob` then disables the Keycloak user and ends its sessions, retrying with the current status until it succeeds.
- **Roles.** Keycloak owns them. Granting ends the user's sessions first, so the new role always goes through the one-time code. The audit log records the request before the call and the result after it. A role inherited from a group cannot be revoked here (`409 ROLE_INHERITED`).

Keycloak is never called while a database transaction is open ([ADR 0003]({{ '/en/developer/decisions/0003-transaction-and-outbox-boundaries.html' | relative_url }})).

## Internal account API

Authoring, delivery and notification use the learner API to synchronize account state. Both endpoints require a service token with `accounts:read`.

| Endpoint | Behavior |
|---|---|
| `GET /internal/v1/accounts/lookup?issuer=…&subject=…` | Returns the linked account’s UUID, status and version. An unknown identity returns `404 ACCOUNT_NOT_FOUND`. |
| `GET /internal/v1/accounts` | Returns linked accounts for backfill. Start without a cursor and use each response’s `nextCursor` as `after` until it is null. The default page size is 500, with a maximum of 1000. |

See `contracts/openapi/learner-internal-api.yaml` for the request and response schemas. Keep `/internal/**` off the public gateway.

Replica workers can apply `core.UserStatusChanged` events. Learner currently exposes read endpoints for account status, and profile creation publishes `core.UserProvisioned`.

## Tables

The database diagram per service is in [system design]({{ '/en/developer/architecture/overview.html' | relative_url }}#data-model).

| Table | Content |
|---|---|
| `users` | `id` (the UUID used by every service), `email`, `display_name`, `status` (`PENDING`, `ACTIVE`, `LOCKED`, `DISABLED`), `password_hash`, `email_verified` |
| `user_roles` | No longer used: roles come from Keycloak. To be dropped in a later release |
| `keycloak_sync` | Whether Keycloak has applied the last lock or unlock |
| `admin_lease` | Makes account administration run one change at a time |
| `oauth_accounts` | Links a user to an external identity, uniquely keyed by `issuer` and `provider_subject` |
| `email_verification_tokens` | Email verification token hash, expiry and use time |
| `refresh_tokens`, `password_reset_tokens` | No endpoint uses them |
