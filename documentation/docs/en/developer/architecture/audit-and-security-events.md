---
layout: default
permalink: /en/developer/architecture/audit-and-security-events.html
title: "Audit log and security events"
lang: en
ref: developer/architecture/audit-and-security-events
---

# Audit log and security events

The administration module lives in identity-service. The Java facades below are usable only inside that service; this page does not promise a cross-service audit consumer for other services.

The `administration` module owns two recording flows shared by every module:

| | Audit log | Security event |
|---|---|---|
| Table | `administration.audit_logs` | `administration.security_events` |
| Records | Who did what to which object | Security events: login, registration, email verification, account lock, unauthorized access, rate limit |
| Facade | `AuditApi` | `SecurityEventApi` |
| Transaction | `MANDATORY`: must run inside the transaction of the audited action | `REQUIRES_NEW`: commits independently of the caller's transaction |
| Who reads | Only the `administration` module | Only the `administration` module |

Other modules call these facades through the `api` named interface; the security event enums live in `administration.dto` so callers never touch `domain`.

## Audit log

```java
auditApi.record(actorId, "USER_REGISTERED", "USER", userId, reason);
```

- `AuditService.record` uses `Propagation.MANDATORY`: calling it outside a transaction is an error. The audit entry and the data change commit or roll back together; an audit trail that can silently drop entries has no legal value.
- `reason` goes through `AuditRedactor` before it is stored.
- `correlation_id` comes from the MDC of the current request (`CorrelationId.currentOrNew()`).

| Column | Notes |
|---|---|
| `actor_id` | UUID of the actor; null for system actions |
| `action` | Required, at most 120 characters |
| `target_type`, `target_id` | The affected object; required |
| `reason` | Optional, redacted |
| `correlation_id` | Required |
| `occurred_at` | Time of recording |

Queries: `AuditApi.findByTarget(targetType, targetId)` and `findByActor(actorId, from, to, limit)`.

## Security event

```java
securityEventApi.record(actorId, SecurityEventType.LOGIN_FAILURE,
        SecurityEventSeverity.WARNING, SecurityEventOutcome.FAILURE,
        ipAddress, userAgent, reason);
```

- `SecurityEventService.record` uses `Propagation.REQUIRES_NEW`: the event is stored even when the caller's transaction rolls back, because a failed login must leave a trace even if the use case ends in an error.
- `SecurityEventSanitizer` cleans the input before storing it:
  - `ip_address`: trimmed, cut to at most 45 characters (enough for IPv6);
  - `user_agent`: trimmed, cut to at most 512 characters, control characters removed;
  - `reason`: passed through `AuditRedactor`.

| Enum | Values |
|---|---|
| `SecurityEventType` | `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `ACCOUNT_LOCKED`, `UNAUTHORIZED_ACCESS`, `RATE_LIMITED`, `REGISTRATION_SUCCESS`, `REGISTRATION_DUPLICATE_EMAIL`, `EMAIL_VERIFICATION_SUCCESS`, `EMAIL_VERIFICATION_FAILURE` |
| `SecurityEventSeverity` | `INFO`, `WARNING`, `CRITICAL` |
| `SecurityEventOutcome` | `SUCCESS`, `FAILURE`, `BLOCKED` |

The value sets are locked by CHECK constraints in the database; a new value needs both the enum change and a migration that widens the constraint.

Queries: `SecurityEventApi.findByActor(actorId, from, to, limit)`, `findByCorrelationId(correlationId)`, `findByEventType(eventType, limit)`.

Indexes: `(actor_id, occurred_at DESC)`, `(event_type, occurred_at DESC)`, `(correlation_id)`, `(ip_address, occurred_at DESC)`.

## Redaction

`AuditRedactor` replaces the value of sensitive `key=value` pairs with `[REDACTED]`, case-insensitively:

```text
password, token, secret, authorization, refresh_token,
access_token, reset_token, verification_token
```

Example: `"login failed password=hunter2"` → `"login failed password=[REDACTED]"`.

The redactor only catches the `key=value` form; never pass raw payloads or headers into `reason`.

## Query limits

Queries with a `limit` are clamped to `1..100`. A null `from` means from the beginning (`Instant.EPOCH`); a null `to` means now.
