# Module ownership

Nitrogen has four services ([ADR 0004](../adr/0004-microservice-split.md)). Each
service has its own PostgreSQL database and contains one or more business
modules. Inside a service, one business module owns one schema, its tables,
repositories, services and REST surface. Other modules may call only `api`,
`dto` and, when it exists, `events`.

## Services, modules and schemas

| Service | Database (local) | Module | Schema | Current owned tables |
|---|---|---|---|---|
| `identity-service` | `nitrogen_identity` | `identity` | `identity` | `users`, `user_roles`, `oauth_accounts`, `refresh_tokens`, `password_reset_tokens`, `email_verification_tokens` |
| | | `administration` | `administration` | `audit_logs`, `security_events` |
| `authoring-service` | `nitrogen_authoring` | `curriculum` | `curriculum` | Schema reserved; no runtime table yet |
| | | `chemistry` | `chemistry` | Schema reserved; no runtime table yet |
| | | `content` | `content` | Schema reserved; no runtime table yet |
| | | `assessment` | `assessment` | Schema reserved; no runtime table yet |
| | | `examination` | `examination` | Schema reserved; no runtime table yet |
| | | `simulation` | `simulation` | Schema reserved; no runtime table yet |
| `practice-service` | `nitrogen_practice` | `practice` | `practice` | `practice_attempts`, `attempt_items`, `exercise_responses`, `grading_runs`, `attempt_topic_results` |
| `learning-service` | `nitrogen_learning` | `progress` | `progress` | Schema reserved; no runtime table yet |
| | | `flashcard` | `flashcard` | Schema reserved; no runtime table yet |
| every service | its own | `integration` | `integration` | `outbox_events`, `processed_messages` (one set per database) |

The mapping lives in `NitrogenModules.SERVICE_MODULES` (`libs/nitrogen-test-support`).

## Migration ownership

- Service migrations live under `services/<service>/src/main/resources/db/migration/<module>/`.
- `integration` migrations live under `libs/nitrogen-platform/src/main/resources/db/migration/integration/` and run in every service database.
- File name convention is `V<timestamp>__<module>_<description>.sql`.
- Version numbers are unique across the whole repository.
- A migration writes only to its owner schema.
- A migration never references a schema of another service: that schema is in another database.
- References between schemas of the same service are allowed only when reviewed and listed in that service's `FlywayMigrationOwnershipTest`. None are approved today.

Database foreign keys across services are impossible; JPA object associations across modules are not allowed either. Cross-service references are bare `UUID` columns, marked in Java with `@ModuleReference("<module>")`.

| Owner | Logical reference | How it is kept consistent |
|---|---|---|
| `practice.practice_attempts.user_id` | `identity.users(id)` | Value is the `sub` claim of the caller's access token; no FK |

## Module dependencies

Declared in each module's `package-info.java` (`@ApplicationModule(allowedDependencies = ...)`) and verified per service by `ModularityTest`:

| Module | Allowed dependencies |
|---|---|
| `identity` | `common`, `platform`, `administration::api`, `administration::dto`, `integration::api`, `integration::dto` |
| Every other business module | `common`, `platform` |

A module may depend only on modules in the same service (plus `integration`, which every service has). `common` and `platform` are open modules from the shared libraries: shared kernel and technical infrastructure (security, messaging, outbox publisher, observability, scheduling).
