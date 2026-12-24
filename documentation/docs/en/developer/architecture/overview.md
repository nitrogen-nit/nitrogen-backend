---
permalink: /en/developer/architecture/overview.html
layout: default
title: "System design"
last_reviewed: 2026-12-25
lang: en
ref: developer/architecture/overview
---

# System design

Nitrogen consists of four Spring Boot services in one Maven multi-module repository. Each service owns its database, and services talk to each other over HTTP and events on RabbitMQ. Keycloak handles sign-in.

## Architectural drivers

- **Data separated by service:** a service reads and writes only its own database; other services' data comes through an API or an event.
- **Independent deployment:** one image per service, built and run separately.
- **Security that does not rely on the internal network:** every service validates access tokens and checks permissions itself, even after a gateway.
- **No lost events:** events are written in the business transaction and delivered at least once; consumers tolerate duplicates.
- **Lean operations for a small team:** runs on one machine with Docker Compose and shares technical code through libraries.

## Top-level design

Authentication uses OIDC for token issuance and JWT Resource Servers at APIs. Authorization is based on principal type, scopes and account state.

```mermaid
flowchart LR
    C("Client") -->|Bearer JWT| A("Nitrogen API")
    A -.->|JWKS| K("Keycloak")
    C -->|OIDC + PKCE| K
    linkStyle default interpolate step
```

*System components and connections*

| Component | Responsibility | Interfaces |
|---|---|---|
| `learner` (:8081) | Accounts, audit and security events, progress, flashcards | REST, events |
| `authoring` (:8082) | Curriculum trees and local account replica | Learner internal API, account events |
| `delivery` (:8083) | Attempts, answers, grading | REST, events |
| `notification` (:8084) | Local account replica | Learner internal API, account events |
| Keycloak | Authentication, session management and token issuance | OIDC, JWKS |
| PostgreSQL | One database per service and one for Keycloak | JDBC |
| RabbitMQ | Moves events between services | AMQP |

### Rationale

| Decision | Why | Trade-off |
|---|---|---|
| One database per service | No service depends on another service's schema | No cross-service foreign keys; eventual consistency |
| Events through a transactional outbox | Events survive broker failures and rolled-back transactions publish nothing | Delivery latency depends on broker health and retries; consumers must be idempotent |
| Local JWT validation against the JWKS | No call to Keycloak per request | Permissions in a token can be stale until it expires |
| `AccountResolver` maps `(iss, sub)` to `users.id` | Decouples external identity from stable business UUIDs and checks account state | Requires trusted state and bounded projection staleness |
| Shared `nitrogen-platform` library | Security, outbox and observability behave the same in every service | A library change means rebuilding every service |

The decision record is [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }}).

## Deployment

```mermaid
flowchart TB
    H["Developer machine · 127.0.0.1"]
    subgraph N["Docker · nitrogen-local"]
        direction LR
        S["Spring Boot<br/>8081–8084"]
        K["Keycloak<br/>8180 → 8080"]
        P["PostgreSQL<br/>5432"]
        R["RabbitMQ<br/>5672 · 15672"]
    end
    H --> N
    linkStyle default interpolate step
```

*Loopback ports and the Docker Compose network*

- `compose.local.yml` runs the containers in the `nitrogen-local` network; ports are bound to `127.0.0.1` only.
- Service images are built from one `Dockerfile` with `--build-arg SERVICE=<service>` and pushed to `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`. CI builds the JAR once outside Docker and uses `--target prebuilt` to copy that exact JAR into the image; the default build (local, Compose) builds the JAR inside Docker.
- Local startup runs all four services in the `web` role for HTTP and scheduled tasks. Authoring, delivery and notification also run separate `worker` containers for account events.
- Commands and configuration are in [setup]({{ '/en/developer/setup.html' | relative_url }}).

## Data model

```mermaid
flowchart LR
    L["learner"] --> LD[("learner_db")]
    A["authoring"] --> AD[("authoring_db")]
    D["delivery"] --> DD[("delivery_db")]
    N["notification"] --> ND[("notification_db")]
    K["Keycloak"] --> KD[("keycloak_db")]
    linkStyle default interpolate step
```

*Databases and schemas by service (dashed: logical references by UUID)*

- Each module owns one schema; a service's migrations create only the schemas of its own modules.
- The `integration` schema (`outbox_events`, `processed_messages`) exists in every database and is created by the platform library.
- References to another service are UUID columns without foreign keys, for example `practice_attempts.user_id`.

The tables per module are listed in [module ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}).

## Inside a service

```mermaid
flowchart TB
    W["Web · Controller"]
    S["Service · Access and transaction"]
    R["Repository · Domain"]
    W --> S --> R
    linkStyle default interpolate step
```

*Layers within a service*

- `web`: controllers, DTOs, permission annotations. No business logic.
- `service`: transactions, per-record permission checks (`AccessPolicy`), outbox writes.
- `repository` + `domain`: Spring Data JPA and entities.
- Modules in the same service call each other through `api` facades; Spring Modulith checks module boundaries.

## Event flow

```mermaid
sequenceDiagram
    participant S as Service
    participant D as PostgreSQL
    participant P as Publisher
    participant R as RabbitMQ
    participant C as Consumer
    S->>D: Save data + outbox
    P->>D: Claim committed event
    P->>R: Publish
    R-->>P: Confirm
    P->>D: PUBLISHED
    R->>C: Deliver event
    Note over C: Deduplicate and commit
    C-->>R: ACK
```

*Path of one event*

A service writes the event to `outbox_events` in the business transaction. `OutboxPublisher` reads the outbox and publishes to `nitrogen.events.v1`; the consumer uses `processed_messages` to skip duplicates. Rejected messages go to the dead letter. Details are in [messaging]({{ '/en/developer/architecture/messaging.html' | relative_url }}).

## Other flows

- Requests with a token and service-to-service calls: [authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).
- Registration and email verification: [Identity]({{ '/en/developer/services/identity.html' | relative_url }}).
- Starting an attempt: [Practice]({{ '/en/developer/services/practice.html' | relative_url }}).
