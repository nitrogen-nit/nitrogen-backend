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

Amended 2026-12-10: services renamed to match plan v3. The first version of this
ADR split into identity, authoring, practice and learning; the current names are
`core` (identity and learning merged), `content` (formerly authoring) and
`learning-runtime` (formerly practice). Local databases are now `core_db`,
`content_db` and `runtime_db`. Module boundaries and the rules below are
unchanged.

## Context

Nitrogen was one Spring Boot application with 12 business modules, each owning
a PostgreSQL schema in one database. The target architecture groups those
modules into the plan v3 business services `core`, `content`,
`learning-runtime` and `notification`, each with its own database; sign-in is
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
| `services/core` | `identity`, `administration`, `progress`, `flashcard` |
| `services/content` | `curriculum`, `chemistry`, `content`, `assessment`, `examination`, `simulation` |
| `services/learning-runtime` | `practice` |

`notification` (NIT-155) and Keycloak (NIT-175) come later under the same rules.

Rules:

1. **One database per service.** Local databases: `core_db`,
   `content_db`, `runtime_db`. Each has its
   own `flyway_history`. A service's migrations may only create and reference
   schemas of its own modules; the `integration` schema is created in every
   service database by the platform library.
2. **No Maven dependency between services.** Services share only `libs/*`.
   Cross-service calls go through events (outbox → RabbitMQ) or HTTP.
3. **Per-service outbox.** The `integration` module moved into
   `nitrogen-platform`, so each service writes its own `outbox_events` and
   `processed_messages` in its own database and publishes after commit, as in
   ADR 0003.
4. **Audit and security events live in core.** `administration` moved with
   `identity`, which is its only caller today. Other services that need audit
   later either get their own audit table or publish events core consumes;
   that is a separate decision.
5. **learning-runtime trusts the token.** The user id comes from the `sub` claim of the
   authenticated request (`AuthenticatedUser.id(...)` in platform). The practice
   module no longer asks identity whether the user exists, `StartPracticeAttemptRequest`
   no longer carries `userId`, `GET /api/v1/practice-attempts` lists the
   caller's own attempts, and the `fk_attempt_user` foreign key is removed.
   `@ModuleReference("identity")` on `PracticeAttempt.userId` stays as
   documentation of the logical reference.
6. **Shared configuration.** `nitrogen-defaults.yml` in the platform library
   holds what used to be `application*.yml` as one multi-document file. Each
   service's `application.yml` imports it and declares only
   `nitrogen.service.{name,database,web-port,worker-port}` and, for core,
   `nitrogen.security.public-post-endpoints`. Imported values win over the
   importing file, so per-service differences must go through these
   placeholders.
7. **Simulation sits in content** for now (definitions). If a runtime part
   appears it is a candidate for learning-runtime; that split needs its own ADR.

Package names do not change, so `vn.nitrogen.<module>` stays stable and Spring
Modulith still verifies module boundaries inside each service.

## Consequences

- One image per service: `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`, built from
  one `Dockerfile` with `--build-arg SERVICE=<service>`.
- Local Compose runs one container per service on ports 8081–8083 against one
  PostgreSQL container holding one database per service (`scripts/postgres-init`). Existing local volumes do not automatically rerun database init scripts.
  Preserve needed data and provision/migrate the databases explicitly; reset is
  only an option for disposable local data.
- `V202608301000__practice_attempt_runtime.sql` was edited to drop the FK. This
  is acceptable only because every service starts from a fresh database. Any
  environment that already applied the old version must be migrated by
  copying the practice schema into `runtime_db` and dropping
  `fk_attempt_user` there; Flyway will report a checksum mismatch on the old
  shared database, which is expected and should not be repaired in place.
- learning-runtime needs a trusted issuer satisfying the UUID subject contract and
  `spring.security.oauth2.resourceserver.jwt.*` configuration. Keycloak is not deployed yet (NIT-175), so nothing issues
  tokens; deploying an external issuer requires an explicit
  identity mapping/subject decision. The
  JWT resource server switches on automatically when a `JwtDecoder` exists.
- Coverage thresholds now apply per Maven module.
- The current GET attempt-by-id endpoint lacks ownership checks. Role/authority
  policies, audience validation and CSRF behavior for bearer writes remain
  follow-up work; service extraction does not establish those guarantees.

## Alternatives considered

- **Service-shaped monolith** (same Maven modules, one deployable): cheaper to
  run, but keeps the shared database and does not exercise the network,
  delivery and consistency problems the split is meant to teach.
- **HTTP call from learning-runtime to core** for user existence: keeps the check
  but makes attempt start depend on core's availability for no integrity
  foreign-key guarantee. Removing it also removes the current-status check;
  a valid token alone does not prove an account is still active.
- **Separate administration service**: an extra deployable fed by events from
  all services; premature while core is its only producer.

## Enforcement

- Each service's `FlywayMigrationOwnershipTest` validates its migrations against
  `NitrogenModules.SERVICE_MODULES` with no approved cross-schema references.
- Each service's `MigrateFromEmptyDbTest` (via `AbstractMigrateFromEmptyDbTest`)
  asserts that no schema of another service exists in its database.
- Each service's `ModularityTest` runs `ApplicationModules.verify()` for its own
  modules; `GlobalArchitectureTest` runs the shared ArchUnit rules.
