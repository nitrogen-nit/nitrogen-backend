---
permalink: /en/developer/decisions/0004-microservice-split.html
layout: default
title: "0004 Split into services"
lang: en
ref: developer/decisions/0004-microservice-split
---

# 0004 Split into services

## Status

Accepted. The obsolete one-application ADR has been removed. Module
encapsulation rules are maintained in [module ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }});
references and local transactions follow ADR 0002–0003.

Services are named after the business capabilities they own:

| Service | Business modules |
|---|---|
| `learner` | identity, administration, progress, flashcard |
| `authoring` | curriculum, chemistry, content, assessment, examination, simulation |
| `delivery` | practice |
| `notification` | email |

The `authoring` / `delivery` pair follows the IMS QTI split: one system authors
and publishes tests, the other delivers them, collects responses and scores
them. One name is used for the `services/<name>` folder, the artifactId,
`spring.application.name`, the `<name>_db` database and the image; a name is a
business noun in kebab-case and never repeats a module name inside the service.
Local databases are now `learner_db`, `authoring_db` and `delivery_db`. Module
boundaries and the rules below are unchanged.

External identities are mapped from `(iss, sub)` through `AccountResolver`, because Keycloak's `sub` is not `users.id` and a valid token does not show whether the account remains active. Details in
[authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).

## Context

Nitrogen was one Spring Boot application with 12 business modules, each owning
a PostgreSQL schema in one database. The target architecture groups those
modules into the business services `learner`, `authoring`,
`delivery` and `notification`, each with its own database; sign-in is
handled by Keycloak.

Cross-service boundary constraints include:

- `practice` called `identity.api.IdentityQueryApi.exists(userId)` in-process
  before starting an attempt.
- `practice.practice_attempts.user_id` had a foreign key to `identity.users(id)`.

## Decision

The repository becomes a Maven multi-module build:

| Maven module | Contents |
|---|---|
| `libs/nitrogen-common` | `vn.nitrogen.common` — shared kernel |
| `libs/nitrogen-platform` | `vn.nitrogen.platform` and `vn.nitrogen.integration` (outbox, processed messages), `nitrogen-defaults.yml`, `integration` migrations |
| `libs/nitrogen-test-support` | `nitrogen.testing.*` — Testcontainers base, test profile, ArchUnit and Flyway rules |
| `services/learner` | `identity`, `administration`, `progress`, `flashcard` |
| `services/authoring` | `curriculum`, `chemistry`, `content`, `assessment`, `examination`, `simulation` |
| `services/delivery` | `practice` |
| `services/notification` | `email` |

Keycloak runs as a separate infrastructure component with its own `keycloak_db` database. The `notification` module is called `email` so it does not repeat the service name.

Rules:

1. **One database per service.** Local databases: `learner_db`,
   `authoring_db`, `delivery_db`. Each has its
   own `flyway_history`. A service's migrations may only create and reference
   schemas of its own modules; the `integration` schema is created in every
   service database by the platform library.
2. **No Maven dependency between services.** Services share only `libs/*`.
   Cross-service calls go through events (outbox → RabbitMQ) or HTTP.
3. **Per-service outbox.** The `integration` module moved into
   `nitrogen-platform`, so each service writes its own `outbox_events` and
   `processed_messages` in its own database and publishes after commit, as in
   ADR 0003.
4. **Audit and security events live in learner.** `administration` moved with
   `identity` as part of the same bounded context. Other services needing audit
   either own their own audit tables or publish events for Learner to consume; this
   requires an explicit design decision.
5. **Services do not call learner to identify the caller.** The authenticated
   request's user id is read through `AuthenticatedUser.id(...)` in platform;
   `AccountResolver` maps the token's `(iss, sub)` to `users.id` and the account status. The practice
   module no longer asks identity whether the user exists, `StartPracticeAttemptRequest`
   no longer carries `userId`, `GET /api/v1/practice-attempts` lists the
   caller's own attempts, and the `fk_attempt_user` foreign key is removed.
   `@ModuleReference("identity")` on `PracticeAttempt.userId` stays as
   documentation of the logical reference.
6. **Shared configuration.** `nitrogen-defaults.yml` in the platform library
   holds what used to be `application*.yml` as one multi-document file. Each
   service's `application.yml` imports it and declares only
   `nitrogen.service.{name,database,web-port,worker-port}` and, for learner,
   `nitrogen.security.public-post-endpoints`. Imported values win over the
   importing file, so per-service differences must go through these
   placeholders.
7. **Simulation definitions belong to authoring.** Runtime simulation capabilities may require a separate bounded context following a dedicated ADR.

Package names do not change, so `vn.nitrogen.<module>` stays stable and Spring
Modulith still verifies module boundaries inside each service.

## Consequences

- One image per service: `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`, built from
  one `Dockerfile` with `--build-arg SERVICE=<service>`.
- Local Compose runs one container per service on ports 8081–8084 against one
  PostgreSQL container holding one database per service (`scripts/postgres-init`), each with its own
  `<service>_owner` (Flyway) and `<service>_app` (runtime, no DDL) roles. Existing local volumes do not automatically rerun database init scripts.
  Preserve needed data and provision/migrate the databases explicitly; reset is
  only an option for disposable local data.
- When migrating from a shared database into service-owned databases, preserve data and replace cross-service foreign keys with logical UUID references. Never rewrite applied Flyway migrations in shared environments; create new migrations and verify checksums.
- Keycloak issues tokens; each service enables the JWT resource server when
  `nitrogen.security.jwt.issuer-uri` is set and validates tokens against the JWKS.
- Coverage thresholds apply to each Maven module.
- Splitting services does not by itself add ownership checks, role-based
  authorization or audience validation; each service applies them through the
  platform library.

## Alternatives considered

- **Service-shaped monolith** (same Maven modules, one deployable): cheaper to
  run, but keeps the shared database and does not exercise the network,
  delivery and consistency problems the split is meant to teach.
- **HTTP call from delivery to learner** for user existence: keeps the check
  but makes attempt start depend on learner's availability for no integrity
  foreign-key guarantee. Removing it also removes the current-status check;
  a valid token alone does not prove an account is still active.
- **Separate administration service**: an extra deployable fed by events from
  all services; premature while learner is its only producer.

## Enforcement

- Each service's `FlywayMigrationOwnershipTest` validates its migrations against
  `NitrogenModules.SERVICE_MODULES` with no approved cross-schema references.
- Each service's `MigrateFromEmptyDbTest` (via `AbstractMigrateFromEmptyDbTest`)
  asserts that no schema of another service exists in its database.
- Each service's `ModularityTest` runs `ApplicationModules.verify()` for its own
  modules; `GlobalArchitectureTest` runs the shared ArchUnit rules.
