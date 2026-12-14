---
permalink: /en/developer/services/identity.html
layout: default
title: "Identity: accounts and registration"
last_reviewed: 2026-12-15
lang: en
ref: developer/services/identity
---

# Identity: accounts and registration

The `identity` module belongs to learner and holds user accounts (`identity.users`) and their links to identity providers. Keycloak handles sign-in, refresh tokens, sign-out and password reset; other services do not read this database and get the user id through `AccountResolver` (see [authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }})).

## Registration and email verification

Two public endpoints: `POST /api/v1/auth/registrations` and `POST /api/v1/auth/email-verifications`.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant R as UserRegistrationService
    participant DB as learner_db
    participant V as EmailVerificationService
    C->>R: email, password, displayName
    R->>R: BCrypt hash (outside the transaction)
    R->>DB: PENDING user, token hash, audit, outbox
    R-->>C: 202 VERIFICATION_PENDING
    C->>V: token from the email
    V->>DB: Find an unused, unexpired token
    V->>DB: email_verified, PENDING → ACTIVE, audit
    V-->>C: 204
```

- An existing email gets exactly the same 202 response (no email is revealed as registered) and records the `REGISTRATION_DUPLICATE_EMAIL` security event.
- A wrong, used or expired token returns `400 EMAIL_VERIFICATION_TOKEN_INVALID`.
- Only the SHA-256 of the token is stored; the raw token travels in the `identity.EmailVerificationRequested` event. TTL: `nitrogen.identity.email-verification.ttl` (default `PT24H`).
- The event is written to the outbox; no consumer under `services/` sends an email from it.

## Tables

The database diagram per service is in [system design]({{ '/en/developer/architecture/overview.html' | relative_url }}#data-model).

| Table | Content |
|---|---|
| `users` | `id` (the UUID used by every service), `email`, `display_name`, `status` (`PENDING`, `ACTIVE`, `LOCKED`, `DISABLED`), `password_hash`, `email_verified` |
| `user_roles` | The user's roles |
| `oauth_accounts` | Links a `provider` + `provider_subject` to a user |
| `email_verification_tokens` | Email verification token hash, expiry and use time |
| `refresh_tokens`, `password_reset_tokens` | No endpoint uses them |
