---
permalink: /en/developer/architecture/overview.html
layout: default
title: "Four-service architecture"
last_reviewed: 2026-12-09
lang: en
ref: developer/architecture/overview
---

# Four-service architecture

## Current structure

| Service / Maven module | Local database | HTTP web / worker | Business modules |
|---|---|---|---|
| services/identity-service | nitrogen_identity | 8081 / 9081 | identity, administration |
| services/authoring-service | nitrogen_authoring | 8082 / 9082 | curriculum, chemistry, content, assessment, examination, simulation |
| services/practice-service | nitrogen_practice | 8083 / 9083 | practice |
| services/learning-service | nitrogen_learning | 8084 / 9084 | progress, flashcard |

Ports and database names come from each service's `application.yml`. Compose currently starts the web role; the worker is a separate role and does not run on its own while web is up.

```mermaid
flowchart LR
  Client[Web / mobile / Swagger] --> ID[identity-service :8081]
  Client --> AU[authoring-service :8082]
  Client --> PR[practice-service :8083]
  Client --> LE[learning-service :8084]
  ID --> IDDB[(nitrogen_identity)]
  AU --> AUDB[(nitrogen_authoring)]
  PR --> PRDB[(nitrogen_practice)]
  LE --> LEDB[(nitrogen_learning)]
  ID --- MQ[(RabbitMQ)]
  AU --- MQ
  PR --- MQ
  LE --- MQ
```

This is the declared application and infrastructure structure; a broker connection does not mean every business event already has a producer and consumer. The repository declares no gateway, Keycloak or notification-service.

## Shared libraries

- nitrogen-common: base entity, UUIDv7, error model and web exception handler.
- nitrogen-platform: security, messaging, observability, scheduling, module integration and `nitrogen-defaults.yml`.
- nitrogen-test-support: Testcontainers, test profile, ArchUnit/Flyway rules in the `nitrogen.testing` package.

A service has no Maven dependency on another service. The `api` facades work only inside the same JVM; communication between services must go through HTTP/event contracts. The shared libraries share technical code; they do not create a shared integration database.

## Database and migrations

Each service has its own database and `flyway_history`; the integration migrations live in the platform library and are loaded into every database. Local Compose currently uses one PostgreSQL user for all four databases: a local convenience, not production permission isolation. Production needs separate credentials and migration permissions per service.

Practice no longer has a foreign key to `identity.users` and no longer calls `IdentityQueryApi`. The current contract requires the token subject to be the UUID `userId`. Settle the issuer, audience, account status and ownership before using the API with real data; see [current security]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).

See [ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}), [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }}), [messaging]({{ '/en/developer/architecture/messaging.html' | relative_url }}) and [setup]({{ '/en/developer/setup.html' | relative_url }}).
