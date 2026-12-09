---
permalink: /en/developer/architecture/overview.html
layout: default
title: "Microservice architecture"
last_reviewed: 2026-12-09
lang: en
ref: developer/architecture/overview
---

# Microservice architecture

## Current structure

| Service / Maven module | Local database | HTTP web / worker | Business modules |
|---|---|---|---|
| services/learner | learner_db | 8081 / 9081 | identity, administration, progress, flashcard |
| services/authoring | authoring_db | 8082 / 9082 | curriculum, chemistry, content, assessment, examination, simulation |
| services/delivery | delivery_db | 8083 / 9083 | practice |
| services/notification | notification_db | 8084 / 9084 | email |

Ports and database names come from each service's `application.yml`. Compose currently starts the web role; the worker is a separate role and does not run on its own while web is up.

```mermaid
flowchart LR
  Client[Web / mobile / Swagger] --> ID[learner :8081]
  Client --> AU[authoring :8082]
  Client --> PR[delivery :8083]
  ID --> IDDB[(learner_db)]
  AU --> AUDB[(authoring_db)]
  PR --> PRDB[(delivery_db)]
  NT[notification :8084] --> NTDB[(notification_db)]
  ID --- MQ[(RabbitMQ)]
  AU --- MQ
  PR --- MQ
  NT --- MQ
```

This is the declared application and infrastructure structure; a broker connection does not mean every business event already has a producer and consumer. notification only consumes events from RabbitMQ; clients do not call it. Plan v3 still adds Keycloak (NIT-175) and Nginx as the entry point (NIT-163); the repository does not declare them yet.

## Shared libraries

- nitrogen-common: base entity, UUIDv7, error model and web exception handler.
- nitrogen-platform: security, messaging, observability, scheduling, module integration and `nitrogen-defaults.yml`.
- nitrogen-test-support: Testcontainers, test profile, ArchUnit/Flyway rules in the `nitrogen.testing` package.

A service has no Maven dependency on another service. The `api` facades work only inside the same JVM; communication between services must go through HTTP/event contracts. The shared libraries share technical code; they do not create a shared integration database.

## Database and migrations

Each service has its own database and `flyway_history`; the integration migrations live in the platform library and are loaded into every database. Local Compose currently uses one PostgreSQL user for all databases: a local convenience, not production permission isolation. Production needs separate credentials and migration permissions per service.

Practice no longer has a foreign key to `identity.users` and no longer calls `IdentityQueryApi`. The current contract requires the token subject to be the UUID `userId`. Settle the issuer, audience, account status and ownership before using the API with real data; see [current security]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).

See [ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}), [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }}), [messaging]({{ '/en/developer/architecture/messaging.html' | relative_url }}) and [setup]({{ '/en/developer/setup.html' | relative_url }}).
