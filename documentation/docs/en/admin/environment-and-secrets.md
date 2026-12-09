---
permalink: /en/admin/environment-and-secrets.html
layout: default
title: "Environment And Secrets"
lang: en
ref: admin/environment-and-secrets
---

# Environment And Secrets

Nitrogen runs four independently packaged services. Each service combines two profile families:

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

Configuration shared by the four services lives in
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
| `web` | `NITROGEN_WEB_PORT` (default per service: identity `8081`, authoring `8082`, practice `8083`, learning `8084`) | On | Off | `NITROGEN_RABBIT_HEALTH_ENABLED` (default `false`; `true` under `local`) |
| `worker` | `NITROGEN_WORKER_PORT` (default web port + 1000, e.g. `9081`; actuator only) | Off | On, manual ack | Always on |

## Required Variables

These have no default outside `local` and must be set for `dev` and `prod`.

| Name | Type | Example | Stored in | Used by |
|---|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Variable | `web,dev` | GitHub Environment variable; runtime service env | Spring profile activation |
| `NITROGEN_ENVIRONMENT` | Variable | `dev` | GitHub Environment variable; AWS SSM `/nitrogen/dev/environment`; Hetzner runtime env | Banner, metrics tag, logs, OpenTelemetry resource |
| `NITROGEN_DB_URL` | Variable | `jdbc:postgresql://db.example:5432/nitrogen?sslmode=require` | GitHub Environment variable; AWS SSM `/nitrogen/dev/db/url`; Hetzner runtime env | Spring datasource |
| `NITROGEN_DB_USER` | Variable | `nitrogen_app` | GitHub Environment variable; AWS SSM `/nitrogen/dev/db/user`; Hetzner runtime env | Spring datasource |
| `NITROGEN_DB_PASSWORD` | Secret | — | AWS Secrets Manager or SSM SecureString `/nitrogen/dev/db/password`; Hetzner host secret | Spring datasource |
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
| `NITROGEN_WEB_PORT` | per service, `8081`–`8084` | per service, `8081`–`8084` | — | — | JVM web server port; Compose currently fixes mappings to 8081–8084 |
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

Outbox settings are described in [Messaging]({{ '/en/developer/architecture/messaging.html' | relative_url }}).

## Optional Local Variables

| Name | Example | Used by |
|---|---|---|
| `NITROGEN_DB_NAME` | `nitrogen` | Docker Compose PostgreSQL bootstrap |
| `NITROGEN_WEB_SCHEME` | `http` | Startup URL logged by `WebStartupReporter`; `open-browser-when-ready.sh` |
| `NITROGEN_WEB_HOST` | `localhost` | Same as above |
| `NITROGEN_RABBIT_MANAGEMENT_PORT` | `15672` | RabbitMQ Management UI host port |
| `NITROGEN_HIBERNATE_SQL_LOG_LEVEL` | `WARN` | `org.hibernate.SQL` level under `local` |
| `NITROGEN_DOCKER_OTLP_ENDPOINT` | `http://host.docker.internal:4318/v1/traces` | OTLP endpoint for the Compose backend container |

## Local Workflow

```bash
cp .env.local.example .env.local
./scripts/local-up.sh
./scripts/local-smoke.sh
./scripts/local-down.sh
```

| Script | What it does |
|---|---|
| `local-up.sh` | Creates `.env.local` from the example if missing, starts PostgreSQL 16 and RabbitMQ Management, builds and starts identity-service, authoring-service, practice-service and learning-service, waits for health, then runs the smoke test |
| `local-smoke.sh` | Checks PostgreSQL and RabbitMQ, backend liveness/readiness, `/actuator/info`, and that Flyway applied SQL migrations with no failures |
| `local-down.sh` | Stops the Compose stack |
| `local-reset.sh --yes` | Stops the stack and deletes the PostgreSQL and RabbitMQ volumes |
| `run-web-dev.sh <service>` | Runs a selected service on the host: `./scripts/run-web-dev.sh practice-service`; installs required reactor libraries first (profiles from `SPRING_PROFILES_ACTIVE`, default `web,local`) |
| `open-browser-when-ready.sh [path]` | Waits for readiness, then opens the browser (default `/swagger-ui.html`, port 8081; set NITROGEN_WEB_PORT for another service) |

PostgreSQL, RabbitMQ and backend ports are bound to `127.0.0.1` only.
RabbitMQ Management is available at `http://localhost:15672` by default.

## IntelliJ Run Configuration

- Working directory: the repository root, so `.env.local` is picked up by the
  application's own `spring.config.import`.
- Active profiles: `web,local`.

Start PostgreSQL and RabbitMQ first (for example `docker compose -f
compose.local.yml up -d postgres rabbitmq`). The startup log prints the backend
URL once the web server is up.

## Per-service isolation

Local Compose uses one PostgreSQL container and the same bootstrap user for all four databases. This is not production credential isolation. Provision a distinct runtime user and migration user per service in shared environments. Never export one NITROGEN_DB_URL for all local service processes.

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
