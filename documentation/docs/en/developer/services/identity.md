---
permalink: /en/developer/services/identity.html
layout: default
title: "Identity: schema and token model"
lang: en
ref: developer/services/identity
---

# Identity: schema and token model

The Identity module belongs to identity-service and shares its database with administration. Other services do not access the Identity repositories or database; see [current authentication]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).

This page describes the foundation of the Identity module: users, roles, OAuth accounts, refresh tokens and password reset tokens.

> **Status:** registration and email verification have endpoints (`POST /api/v1/auth/registrations`, `POST /api/v1/auth/email-verifications`). The refresh token and password reset flows below are still **design only** and have no HTTP endpoint. Other services do not read users from Identity; they take the user id from the `sub` claim of the access token (ADR 0004).

## Class diagram

```mermaid
classDiagram
    User "1" --> "*" OAuthAccount : links
    User "1" --> "*" RefreshToken : owns
    User "1" --> "*" PasswordResetToken : owns
    User "1" --> "*" EmailVerificationToken : owns
    User "1" --> "*" UserRole : has

    class User {
        UUID id
        String email
        String displayName
        UserStatus status
        String passwordHash
        boolean emailVerified
        Instant emailVerifiedAt
        String timezone
        Instant lastLoginAt
        long rowVersion
    }

    class UserRole {
        UUID userId
        String role
        Instant assignedAt
    }

    class OAuthAccount {
        UUID id
        User user
        String provider
        String providerSubject
        String providerEmail
        Instant linkedAt
        Instant updatedAt
        long rowVersion
    }

    class RefreshToken {
        UUID id
        User user
        String tokenHash
        Instant issuedAt
        Instant expiresAt
        Instant revokedAt
        long rowVersion
    }

    class PasswordResetToken {
        UUID id
        User user
        String tokenHash
        Instant issuedAt
        Instant expiresAt
        Instant consumedAt
        long rowVersion
    }
```

## Registration and email verification flow

`POST /api/v1/auth/registrations` and `POST /api/v1/auth/email-verifications` are public endpoints.

```mermaid
flowchart TD
    A[Client sends email, password, displayName] --> B[Check password ≤ 72 bytes, BCrypt hash outside the transaction]
    B --> C{Email already exists?}
    C -- Yes --> D[Security event REGISTRATION_DUPLICATE_EMAIL]
    C -- No --> E[Create PENDING user + hashed email_verification_tokens]
    E --> F[Audit USER_REGISTERED + outbox UserRegistered, EmailVerificationRequested]
    F --> G[Commit, then security event REGISTRATION_SUCCESS]
    D --> H[202 VERIFICATION_PENDING, identical on both branches]
    G --> H
    H --> I[User opens the link, client sends the token]
    I --> J{Token exists, unused, not expired?}
    J -- No --> K[400 EMAIL_VERIFICATION_TOKEN_INVALID, one generic error]
    J -- Yes --> L[consumed_at, email_verified, PENDING → ACTIVE, audit USER_EMAIL_VERIFIED]
    L --> M[204]
```

- The response never reveals whether an email exists: same status, same body, no user id; the duplicate branch still hashes the password.
- Only the SHA-256 of the token (256 random bits) is stored. The raw token appears only in the `identity.EmailVerificationRequested` payload for the email sender; `identity.UserRegistered` carries neither email nor token.
- Token TTL: `nitrogen.identity.email-verification.ttl` (default `PT24H`).

There is no production RabbitListener/SMTP consumer under `services/` yet that turns the email-verification event into an email. The diagram describes token handling once the client has a token; a successful outbox publish does not prove that an email was delivered.

## Password reset flow (design)

```mermaid
flowchart TD
    A[User requests a password reset] --> B[Create raw reset token]
    B --> C[Hash token]
    C --> D[Store password_reset_tokens]
    D --> E[Email the reset link]
    E --> F[User opens the reset link]
    F --> G[Hash the token from the link]
    G --> H[Find a valid token]
    H --> I{Token exists, unused, not expired?}
    I -- No --> J[Return invalid token error]
    I -- Yes --> K[Update password_hash]
    K --> L[Set consumed_at]
    L --> M[Password reset complete]
```

## Refresh token flow (design)

```mermaid
flowchart TD
    A[Client sends refresh token] --> B[Hash refresh token]
    B --> C[Find valid refresh_tokens]
    C --> D{Token exists, not revoked, not expired?}
    D -- No --> E[Return 401]
    D -- Yes --> F[Issue new access token]
    F --> G[Depending on policy: rotate refresh token]
    G --> H[Return token response]
```

## Database tables

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : has
    USERS ||--o{ OAUTH_ACCOUNTS : links
    USERS ||--o{ REFRESH_TOKENS : owns
    USERS ||--o{ PASSWORD_RESET_TOKENS : owns

    USERS {
        uuid id PK
        varchar email
        varchar display_name
        varchar status
        varchar password_hash
        boolean email_verified
        timestamptz email_verified_at
        varchar timezone
        timestamptz last_login_at
        bigint row_version
    }

    USER_ROLES {
        uuid user_id PK,FK
        varchar role PK
        timestamptz assigned_at
    }

    OAUTH_ACCOUNTS {
        uuid id PK
        uuid user_id FK
        varchar provider
        varchar provider_subject
        varchar provider_email
        bigint row_version
    }

    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token_hash
        timestamptz issued_at
        timestamptz expires_at
        timestamptz revoked_at
        bigint row_version
    }

    PASSWORD_RESET_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token_hash
        timestamptz issued_at
        timestamptz expires_at
        timestamptz consumed_at
        bigint row_version
    }
```
