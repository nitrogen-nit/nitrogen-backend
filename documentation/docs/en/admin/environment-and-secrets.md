---
permalink: /en/admin/environment-and-secrets.html
layout: default
title: "Environment And Secrets"
lang: en
ref: admin/environment-and-secrets
---

# Environment And Secrets

Nitrogen runs independently packaged services. Each service combines two profile families:

| Profile family | Values | Purpose |
|---|---|---|
| Runtime mode | `web`, `worker` | Selects the application role. |
| Environment | `local`, `dev`, `prod` | Selects configuration source and operational safety rules. |

Use profiles in pairs:

```text
SPRING_PROFILES_ACTIVE=web,local
SPRING_PROFILES_ACTIVE=worker,dev
SPRING_PROFILES_ACTIVE=web,prod
```

Configuration shared by the services lives in
`libs/nitrogen-platform/src/main/resources/nitrogen-defaults.yml`, one
multi-document file with a document per profile (`web`, `worker`, `local`,
`dev`, `prod`). Each service's `application.yml` imports it and declares only
`nitrogen.service.*` (name, local database, default ports). Shared development
and production environments must provide endpoints and credentials through
environment variables or a secret store, **per service**: each service gets its
own `NITROGEN_DB_URL`, user and password ([ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }})).

`web` and `worker` both activate the `core` profile group automatically, so
cross-module facades (`@Profile("core")`) exist in either mode. Tests run with
the `test` profile (`application-test.yml` in `libs/nitrogen-test-support`), where
Testcontainers supplies PostgreSQL and RabbitMQ.

`nitrogen-defaults.yml` also imports `optional:file:.env.local[.properties]`, so a
process started from the repository root reads `.env.local` directly.

## Profile Behavior

| Profile | Flyway | Hibernate DDL | Credential source | Intended use |
|---|---:|---|---|---|
| `local` | Enabled | `validate` | `.env.local`, falling back to safe local defaults in the `local` document of `nitrogen-defaults.yml` (database `nitrogen_<service>` on localhost) | Developer laptop |
| `dev` | Enabled | `validate` | GitHub Environment, AWS SSM Parameter Store, or runtime host env | Shared development |
| `prod` | Disabled | `validate` | GitHub Environment plus production host secret store | Production runtime |

Production keeps Flyway disabled in the application process. The deployment
pipeline must run migration as a separate step before rolling out the app.

| Runtime mode | HTTP port | Scheduler / outbox publisher | RabbitMQ listeners | Rabbit health |
|---|---|---|---|---|
| `web` | `NITROGEN_WEB_PORT` (default per service: learner `8081`, authoring `8082`, delivery `8083`, notification `8084`) | On | Off | `NITROGEN_RABBIT_HEALTH_ENABLED` (default `false`; `true` under `local`) |
| `worker` | `NITROGEN_WORKER_PORT` (default web port + 1000, e.g. `9081`; actuator only) | Off | On, manual ack | Always on |

## Required Variables

These have no default outside `local` and must be set for `dev` and `prod`.

| Name | Type | Example | Stored in | Used by |
|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Variable | `web,dev` | GitHub Environment variable; runtime service env | Spring profile activation |
| `NITROGEN_ENVIRONMENT` | Variable | `dev` | GitHub Environment variable; AWS SSM `/nitrogen/dev/environment`; Hetzner runtime env | Banner, metrics tag, logs, OpenTelemetry resource |
| `NITROGEN_DB_URL` | Variable | `jdbc:postgresql://db.example:5432/learner_db?sslmode=require` | GitHub Environment variable; AWS SSM `/nitrogen/dev/db/url`; Hetzner runtime env | Spring datasource |
| `NITROGEN_DB_USER` | Variable | `learner_app` | GitHub Environment variable; AWS SSM `/nitrogen/dev/db/user`; Hetzner runtime env | Spring datasource (app role, DML only) |
| `NITROGEN_DB_PASSWORD` | Secret | — | AWS Secrets Manager or SSM SecureString `/nitrogen/dev/db/password`; Hetzner host secret | Spring datasource |
| `NITROGEN_DB_MIGRATION_USER` | Variable | `learner_owner` | GitHub Environment variable; migration step env | Flyway (owner role, DDL). Falls back to `NITROGEN_DB_USER` |
| `NITROGEN_DB_MIGRATION_PASSWORD` | Secret | — | Migration step secret | Flyway. Falls back to `NITROGEN_DB_PASSWORD` |
| `NITROGEN_JWT_ISSUER_URI` | Variable | `https://auth.example/realms/nitrogen` | GitHub Environment variable; Hetzner runtime env | Accepted `iss` claim. Required in dev/prod |
| `NITROGEN_JWT_JWK_SET_URI` | Variable | `https://auth.example/realms/nitrogen/protocol/openid-connect/certs` | GitHub Environment variable; Hetzner runtime env | Public keys for signature checks. Required in dev/prod |
| `NITROGEN_JWT_AUDIENCE` | Variable | `nitrogen-api` | GitHub Environment variable | Value the `aud` claim must contain. Defaults to `nitrogen-api` |
| `NITROGEN_JWT_USER_ID_CLAIM` | Variable | `sub` | — | Claim holding the user id (UUID). Used only by `ClaimAccountResolver` (test profile only, when `allow-claim-account-resolver=true`) |
| `NITROGEN_JWT_USER_CLIENTS` | Variable | `nitrogen-web` | GitHub Environment variable | Clients (`azp`) allowed to send user tokens, comma-separated. Defaults to `nitrogen-web` |
| `NITROGEN_JWT_SERVICE_CLIENTS` | Variable | `delivery-service` | GitHub Environment variable | Clients (`azp`) allowed to call as a service, comma-separated. Defaults to `authoring-service`, `delivery-service`, `notification-service` |
| `NITROGEN_LEARNER_BASE_URL` | Variable | `http://learner.internal:8081` | Authoring, delivery and notification runtime env | Learner internal API. Required in dev/prod |
| `NITROGEN_LEARNER_TOKEN_URI` | Variable | `https://auth.example/realms/nitrogen/protocol/openid-connect/token` | Authoring, delivery and notification runtime env | Where the service requests its service token. Required in dev/prod |
| `NITROGEN_LEARNER_CLIENT_SECRET` | Secret | — | One secret per service | Secret of the `<service>-service` client, different for each service. Required in dev/prod. Local: `NITROGEN_<SERVICE>_SERVICE_CLIENT_SECRET` in `.env.local` |
| `NITROGEN_KEYCLOAK_ADMIN_REALM_URL` | Variable | `http://keycloak:8080/admin/realms/nitrogen` | Learner only | Keycloak Admin API of the realm. Required in dev/prod |
| `NITROGEN_KEYCLOAK_ADMIN_TOKEN_URI` | Variable | `http://keycloak:8080/realms/nitrogen/protocol/openid-connect/token` | Learner only | Token endpoint for that API. Required in dev/prod |
| `NITROGEN_KEYCLOAK_ADMIN_CLIENT_SECRET` | Secret | — | Learner only | Secret of the `learner-service` client. Required in dev/prod. Local: `NITROGEN_LEARNER_SERVICE_CLIENT_SECRET` in `.env.local` |
| `NITROGEN_RABBIT_HOST` | Variable | `rabbitmq.internal` | GitHub Environment variable; AWS SSM `/nitrogen/dev/rabbit/host`; Hetzner runtime env | Spring AMQP |
| `NITROGEN_RABBIT_PORT` | Variable | `5672` | GitHub Environment variable; AWS SSM `/nitrogen/dev/rabbit/port`; Hetzner runtime env | Spring AMQP |
| `NITROGEN_RABBIT_USER` | Variable | `nitrogen_app` | GitHub Environment variable; AWS SSM `/nitrogen/dev/rabbit/user`; Hetzner runtime env | Spring AMQP |
| `NITROGEN_RABBIT_PASSWORD` | Secret | — | AWS Secrets Manager or SSM SecureString `/nitrogen/dev/rabbit/password`; Hetzner host secret | Spring AMQP |

`NITROGEN_OTLP_ENDPOINT` is also required in practice whenever tracing is
enabled outside a laptop: its default is `http://localhost:4318/v1/traces`.

## Variables With Defaults

| Name | Default | Local | Dev | Prod | Used by |
|---|---|---|---|---|---|
| `NITROGEN_DB_POOL_SIZE` | `10` | `5` | small shared value | capacity value | HikariCP |
| `NITROGEN_RABBIT_HEALTH_ENABLED` | `false` | `true` | `false` for web | `false` for web | Actuator health (worker ignores it and always checks Rabbit) |
| `NITROGEN_LOG_LEVEL` | `INFO` | `INFO` | `INFO`, `DEBUG` temporarily | `INFO` | `vn.nitrogen` log level |
| `NITROGEN_APPLICATION_VERSION` | `spring.application.version` or `unknown` | `local` | image tag or git sha | release tag or git sha | Banner, metrics tag, logs, OpenTelemetry resource |
| `NITROGEN_TRACING_ENABLED` | `false` | `false` | `true` | `true` | Micrometer/OpenTelemetry tracing |
| `NITROGEN_TRACING_SAMPLING_PROBABILITY` | `0.0` | `0.0` | `1.0` | `0.1` | Trace sampling |
| `NITROGEN_OTLP_ENDPOINT` | `http://localhost:4318/v1/traces` | same | collector URL | collector URL | OTLP trace export |
| `NITROGEN_WEB_PORT` | per service, `8081`–`8084` | per service, `8081`–`8084` | — | — | JVM web server port; Compose fixes the mappings to 8081–8084 |
| `NITROGEN_WORKER_PORT` | per service, `9081`–`9084` | — | — | — | `worker` server port |
| `NITROGEN_RABBIT_PREFETCH` | `10` | | | | Worker listener prefetch |
| `NITROGEN_RABBIT_CONCURRENCY` | `2` | | | | Worker listener consumers |
| `NITROGEN_RABBIT_MAX_CONCURRENCY` | `8` | | | | Worker listener max consumers |
| `NITROGEN_OUTBOX_PUBLISH_INTERVAL` | `PT5S` | | | | Outbox publisher (web) |
| `NITROGEN_OUTBOX_BATCH_SIZE` | `100` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_LEASE_DURATION` | `PT30S` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_CONFIRM_TIMEOUT` | `PT10S` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_MAX_RETRIES` | `8` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_RETRY_BASE_DELAY` | `PT5S` | | | | Outbox publisher |
| `NITROGEN_OUTBOX_RETRY_MAX_DELAY` | `PT15M` | | | | Outbox publisher |
| `NITROGEN_REPLICA_MAX_STALENESS` | `PT4M` | | | | Authoring, delivery and notification ask learner to refresh older entries. Set a positive duration up to `PT5M`. |
| `NITROGEN_REPLICA_BACKFILL_ENABLED` | `true` | | | | Replica services (web) copy accounts from learner |
| `NITROGEN_REPLICA_BACKFILL_INTERVAL` | `PT6H` | | | | Time between successful backfill runs |

Outbox settings are described in [Messaging]({{ '/en/developer/architecture/messaging.html' | relative_url }}).

## Optional Local Variables

| Name | Example | Used by |
|---|---|---|
| `NITROGEN_POSTGRES_DB`, `NITROGEN_POSTGRES_USER`, `NITROGEN_POSTGRES_PASSWORD` | `nitrogen` | Docker Compose PostgreSQL superuser (init script, administration) |
| `NITROGEN_SERVICE_DB_PASSWORD` | `nitrogen` | Shared password of the `<service>_owner`, `<service>_app` and `keycloak_owner` roles (init script, local services) |
| `NITROGEN_<ROLE>_PASSWORD` | `NITROGEN_LEARNER_APP_PASSWORD` | Overrides one role's password in the init script |
| `NITROGEN_WEB_SCHEME` | `http` | Startup URL logged by `WebStartupReporter`; `open-browser-when-ready.sh` |
| `NITROGEN_WEB_HOST` | `localhost` | Same as above |
| `NITROGEN_RABBIT_MANAGEMENT_PORT` | `15672` | RabbitMQ Management UI host port |
| `NITROGEN_KEYCLOAK_VERSION` | `26.5.6` | Keycloak image tag in `compose.local.yml` |
| `NITROGEN_KEYCLOAK_OWNER_PASSWORD` | `NITROGEN_SERVICE_DB_PASSWORD`, then `nitrogen` | Password Keycloak sends for `keycloak_owner`. The Postgres container initializes the role with `NITROGEN_SERVICE_DB_PASSWORD`, so both values must match unless the role password has been changed in PostgreSQL. |
| `NITROGEN_KEYCLOAK_ADMIN_USERNAME` | empty | Local Keycloak bootstrap admin user (`KC_BOOTSTRAP_ADMIN_USERNAME`) |
| `NITROGEN_KEYCLOAK_ADMIN_PASSWORD` | empty | Local Keycloak bootstrap admin password |
| `NITROGEN_HIBERNATE_SQL_LOG_LEVEL` | `WARN` | `org.hibernate.SQL` level under `local` |
| `NITROGEN_DOCKER_OTLP_ENDPOINT` | `http://host.docker.internal:4318/v1/traces` | OTLP endpoint for the Compose backend container |

## Local Workflow

```bash
./scripts/local-up.sh
./scripts/local-smoke.sh
./scripts/local-down.sh
```

| Script | What it does |
|---|---|
| `local-up.sh` | Creates `.env.local` from the example if missing, starts PostgreSQL 18 and RabbitMQ Management, builds and starts learner, authoring, delivery and notification, starts the three account-event workers, then runs the smoke test when the containers are healthy |
| `local-smoke.sh` | Checks PostgreSQL and RabbitMQ, backend liveness/readiness, `/actuator/info`, successful Flyway migrations, the replica tables, and active consumers for the account queues |
| `local-down.sh` | Stops the Compose stack |
| `local-reset.sh --yes` | Stops the stack and deletes the PostgreSQL and RabbitMQ volumes |
| `run-web-dev.sh <service>` | Runs a selected service on the host: `./scripts/run-web-dev.sh delivery`; installs required reactor libraries first (profiles from `SPRING_PROFILES_ACTIVE`, default `web,local`) |
| `open-browser-when-ready.sh [path]` | Waits for readiness, then opens the browser (default `/swagger-ui.html`, port 8081; set NITROGEN_WEB_PORT for another service) |

PostgreSQL, RabbitMQ and backend ports are bound to `127.0.0.1` only.
RabbitMQ Management is available at `http://localhost:15672` by default. For Keycloak startup and replica client secrets, see [local setup]({{ '/en/developer/setup.html' | relative_url }}).

## IntelliJ Run Configuration

- Working directory: the repository root, so `.env.local` is picked up by the
  application's own `spring.config.import`.
- Active profiles: `web,local`.

Start PostgreSQL and RabbitMQ first (for example `docker compose -f
compose.local.yml up -d postgres rabbitmq`). The startup log prints the backend
URL once the web server is up.

## Per-service isolation

Local Compose uses one PostgreSQL container, but each service has its own database and two roles created by `scripts/postgres-init`: `<service>_owner` owns the database and runs Flyway, `<service>_app` only gets `SELECT/INSERT/UPDATE/DELETE` through the owner's default privileges. The app role cannot run DDL, and no role can connect to another service's database (`REVOKE ALL ON DATABASE ... FROM PUBLIC`). Each service's `DatabaseRoleTest` checks these grants on a real PostgreSQL. Shared environments follow the same model: `NITROGEN_DB_USER` is the app role, `NITROGEN_DB_MIGRATION_USER` the owner role, each with its own password. Never export one NITROGEN_DB_URL for all local service processes.

For direct JVM/IDE launches, working directory controls optional .env.local import. Check that old NITROGEN_DB_URL or NITROGEN_WEB_PORT values do not override each service default.

## Shared Dev On AWS

Recommended storage for the current learning setup:

| Category | Storage |
|---|---|
| Non-sensitive values | GitHub Environment `development` variables or AWS SSM String parameters |
| Passwords/tokens | AWS Secrets Manager or SSM SecureString |
| RDS password rotation | Rotate through AWS, then update the app runtime secret |

The `dev` profile expects every endpoint and credential to be supplied. It does
not contain localhost fallbacks.

## Production Runtime

For production on Hetzner or another VM target, keep runtime secrets on the host
or in the platform secret store. GitHub Actions should pass deployment metadata
and only the secrets required to authenticate to the host. The application
container receives the same variable names from this contract.

Do not commit `.env.local`, copied `.pem` files, database passwords, broker
passwords, AWS keys, SSH keys, or Sonar tokens.
