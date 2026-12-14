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

Amended 2026-12-10: services renamed. The first version of this ADR split into
identity, authoring, practice and learning; plan v3 and Jira call these services
core, content and learning-runtime. The current names describe the business
capability each service owns:

| Current name | Contains | Name in plan v3 / Jira |
|---|---|---|
| `learner` | identity, administration, progress, flashcard | `core` |
| `authoring` | curriculum, chemistry, content, assessment, examination, simulation | `content` |
| `delivery` | practice | `learning-runtime` |
| `notification` | email | `notification` |

The `authoring` / `delivery` pair follows the IMS QTI split: one system authors
and publishes tests, the other delivers them, collects responses and scores
them. One name is used for the `services/<name>` folder, the artifactId,
`spring.application.name`, the `<name>_db` database and the image; a name is a
business noun in kebab-case and never repeats a module name inside the service.
Local databases are now `learner_db`, `authoring_db` and `delivery_db`. Module
boundaries and the rules below are unchanged.

Amended 2026-12-15: rule 5 changes from "trust the `sub` claim" to mapping `(iss, sub)`
through `AccountResolver`, because Keycloak's `sub` is not `users.id` and a valid token does
not show that the account is still active. Details in
[authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).

## Context

Nitrogen was one Spring Boot application with 12 business modules, each owning
a PostgreSQL schema in one database. The target architecture groups those
modules into the business services `learner`, `authoring`,
`delivery` and `notification`, each with its own database; sign-in is
handled by Keycloak.

Only `identity`, `administration`, `integration` and `practice` contained
runtime code at the time of the split. Two couplings crossed the future service
lines:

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
   `identity`, which is its only caller today. Other services that need audit
   later either get their own audit table or publish events learner consumes;
   that is a separate decision.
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
7. **Simulation sits in authoring** for now (definitions). If a runtime part
   appears it is a candidate for delivery; that split needs its own ADR.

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
- `V202608301000__practice_attempt_runtime.sql` was edited to drop the FK. This
  is acceptable only because every service starts from a fresh database. Any
  environment that already applied the old version must be migrated by
  copying the practice schema into `delivery_db` and dropping
  `fk_attempt_user` there; Flyway will report a checksum mismatch on the old
  shared database, which is expected and should not be repaired in place.
- Keycloak issues tokens; each service enables the JWT resource server when
  `nitrogen.security.jwt.issuer-uri` is set and validates tokens against the JWKS.
- Coverage thresholds now apply per Maven module.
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
