---
permalink: /developer/services/identity.html
layout: default
title: "Identity: tài khoản và đăng ký"
last_reviewed: 2026-12-15
lang: vi
ref: developer/services/identity
---

# Identity: tài khoản và đăng ký

Module `identity` thuộc learner, giữ tài khoản người dùng (`identity.users`) và liên kết với nhà cung cấp định danh. Đăng nhập, refresh token, đăng xuất và đặt lại mật khẩu do Keycloak đảm nhận; service khác không đọc database này mà nhận user id qua `AccountResolver` (xem [authentication và authorization]({{ '/developer/security/authentication-and-authorization.html' | relative_url }})).

## Đăng ký và xác minh email

Hai endpoint công khai: `POST /api/v1/auth/registrations` và `POST /api/v1/auth/email-verifications`.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant R as UserRegistrationService
    participant DB as learner_db
    participant V as EmailVerificationService
    C->>R: email, password, displayName
    R->>R: Băm BCrypt (ngoài transaction)
    R->>DB: User PENDING, token hash, audit, outbox
    R-->>C: 202 VERIFICATION_PENDING
    C->>V: token từ email
    V->>DB: Tìm token chưa dùng, chưa hết hạn
    V->>DB: email_verified, PENDING → ACTIVE, audit
    V-->>C: 204
```

- Email đã tồn tại vẫn nhận đúng phản hồi 202 như trên (không lộ email nào đã đăng ký), và ghi security event `REGISTRATION_DUPLICATE_EMAIL`.
- Token sai, đã dùng hoặc hết hạn đều trả `400 EMAIL_VERIFICATION_TOKEN_INVALID`.
- Chỉ lưu SHA-256 của token; token thô nằm trong event `identity.EmailVerificationRequested`. TTL: `nitrogen.identity.email-verification.ttl` (mặc định `PT24H`).
- Event được ghi vào outbox; trong `services/` không có consumer nào gửi email từ event này.

## Bảng dữ liệu

Sơ đồ database theo service ở [thiết kế hệ thống]({{ '/developer/architecture/overview.html' | relative_url }}).

| Bảng | Nội dung |
|---|---|
| `users` | `id` (UUID dùng trong mọi service), `email`, `display_name`, `status` (`PENDING`, `ACTIVE`, `LOCKED`, `DISABLED`), `password_hash`, `email_verified` |
| `user_roles` | Role của user |
| `oauth_accounts` | Liên kết `provider` + `provider_subject` với user |
| `email_verification_tokens` | Hash token xác minh email, hạn và thời điểm dùng |
| `refresh_tokens`, `password_reset_tokens` | Không có endpoint nào dùng |
