---
layout: default
permalink: /en/developer/setup.html
title: "Local setup and IntelliJ"
last_reviewed: 2026-12-25
lang: en
ref: developer/setup
---

# Local setup and IntelliJ

Commands run from the `nitrogen-backend` repository root unless noted otherwise. The guide covers `learner`, `authoring`, `delivery` and `notification`.

## Requirements

| Tool | Needed for |
|---|---|
| Git | Cloning the repository and working on branches |
| Docker Engine / Docker Desktop, Compose v2 | Running PostgreSQL, RabbitMQ, Keycloak, backend containers and Testcontainers |
| JDK 21 | Running Maven, the backend or tests on the host; not required if everything runs in Docker |
| Bash and curl | Running the local scripts and smoke test |
| jq | Extracting an access token for Keycloak Client Credentials checks |
| IntelliJ IDEA, DataGrip or DBeaver | Optional, for development and browsing the database |

The Maven Wrapper is included, so Maven does not need to be installed. The commands below run from the `nitrogen-backend` folder in Bash or zsh on macOS/Linux; on Windows, use WSL2.

```bash
git --version
docker version
docker compose version
java -version
```

The Docker daemon must be running. The first build needs Internet access to download the Maven distribution, dependencies and container images.

## Local setup

### Clone and create the configuration

```bash
git clone https://github.com/nitrogen-nit/nitrogen-backend.git
cd nitrogen-backend
cp .env.local.example .env.local
```

If `.env.local` already exists, keep it and compare it with `.env.local.example` instead of overwriting it. `.env.local` is excluded from Git.

Default values for the local environment:

```dotenv
SPRING_PROFILES_ACTIVE=web,local
NITROGEN_ENVIRONMENT=local
NITROGEN_POSTGRES_DB=nitrogen
NITROGEN_POSTGRES_USER=nitrogen
NITROGEN_POSTGRES_PASSWORD=nitrogen
NITROGEN_SERVICE_DB_PASSWORD=nitrogen
NITROGEN_RABBIT_HOST=localhost
NITROGEN_RABBIT_PORT=5672
NITROGEN_RABBIT_USER=nitrogen
NITROGEN_RABBIT_PASSWORD=nitrogen
```

`NITROGEN_POSTGRES_*` is the PostgreSQL container superuser, used only by the init script and for administration. Services never use it: each service runs as `<service>_app` (read/write data only) and Flyway runs as `<service>_owner` (creates and changes schemas). `NITROGEN_SERVICE_DB_PASSWORD` is the shared local password for those roles.

`.env.local` does not set `NITROGEN_DB_URL`, `NITROGEN_DB_USER`, `NITROGEN_DB_MIGRATION_USER` or `NITROGEN_WEB_PORT`: they differ per service and default to the service's `application.yml` (`nitrogen.service.name`, `nitrogen.service.database`, `nitrogen.service.web-port`). If an older `.env.local` still has `NITROGEN_DB_USER=nitrogen`, remove that line, otherwise services run on the host would use the superuser.

This is an excerpt of the example file, not a replacement for it. The sample credentials are for local use only. If an old file points to RDS, change the URL and credentials back to the Docker PostgreSQL before running the backend on the host.

### Option A: run everything in Docker

```bash
./scripts/local-up.sh
```

The script creates `.env.local` if missing, starts PostgreSQL and RabbitMQ, builds and starts all four web services, then starts the authoring, delivery and notification workers. It runs the smoke checks after the containers are healthy. Run it again after changing code to rebuild the containers.

PostgreSQL runs `scripts/postgres-init/01-create-service-databases.sh` **only when the volume is empty**. It creates:

| Database | Owner role (Flyway, DDL) | App role (runtime, DML only) |
|---|---|---|
| `learner_db` | `learner_owner` | `learner_app` |
| `authoring_db` | `authoring_owner` | `authoring_app` |
| `delivery_db` | `delivery_owner` | `delivery_app` |
| `notification_db` | `notification_owner` | `notification_app` |
| `keycloak_db` | `keycloak_owner` | — |

The app role cannot run DDL, and no service role can connect to another service's database. A volume created before these roles existed does not have them, so Flyway fails to log in as `<service>_owner`. If you need to keep the data, back it up and recreate the databases with the script. Use `./scripts/local-reset.sh --yes` only for local data you can throw away.

Default addresses:

| Service | Port | Swagger UI | Database |
|---|---|---|---|
| `learner` | 8081 | http://localhost:8081/swagger-ui.html | `learner_db` |
| `authoring` | 8082 | http://localhost:8082/swagger-ui.html | `authoring_db` |
| `delivery` | 8083 | http://localhost:8083/swagger-ui.html | `delivery_db` |
| `notification` | 8084 | http://localhost:8084/swagger-ui.html | `notification_db` |

OpenAPI JSON and readiness use the same port: `/v3/api-docs`, `/actuator/health/readiness`. RabbitMQ Management is at http://localhost:15672 with the sample account `nitrogen` / `nitrogen`. PostgreSQL is at `localhost:5432`.

To sign in or call protected APIs, start Keycloak as shown below.

### Option B: backend on the host, infrastructure in Docker

Use this when debugging or changing one service. The other services can keep running in Compose as long as ports do not clash.

```bash
# If that service is running in a container (option A), stop its container first.
docker compose --env-file .env.local -f compose.local.yml stop delivery

# Start the database and broker and wait for the health checks.
docker compose --env-file .env.local -f compose.local.yml up -d --wait postgres rabbitmq

# Check Java/Maven, then run one service on the host.
./mvnw -v
./scripts/run-web-dev.sh delivery
```

The script installs the libraries under `libs/` into `~/.m2`, then runs the service module alone with the profiles from `SPRING_PROFILES_ACTIVE`, default `web,local`. Stop it with `Ctrl+C`.

A backend on the host connects to `localhost`; a backend in Compose connects to the `postgres` and `rabbitmq` hostnames that Compose passes in. Inside a container, `localhost` is the container itself.

### Check and manage the environment

```bash
# Check containers and logs.
docker compose --env-file .env.local -f compose.local.yml ps
docker compose --env-file .env.local -f compose.local.yml logs --tail=100 learner

# Rerun the smoke test with all four web services and the account-event workers running.
./scripts/local-smoke.sh

# Stop the containers, keep the PostgreSQL and RabbitMQ data.
./scripts/local-down.sh
```

If a backend runs in IntelliJ or a terminal, stop that process separately before shutting down the infrastructure.

Only when you want to recreate all local data:

```bash
# DELETES the local PostgreSQL and RabbitMQ volumes.
./scripts/local-reset.sh --yes
./scripts/local-up.sh
```

A reset is not a normal setup step and is never used to fix a shared database.

## Running in IntelliJ IDEA

1. Open the `nitrogen-backend` folder or `pom.xml` as a Maven project.
2. Set the **Project SDK** and the Maven Runner JRE to **JDK 21**; select the Maven Wrapper.
3. Follow **Option B** above to start PostgreSQL and RabbitMQ, skipping the script that runs the backend if you run it from the IDE.
4. Create a Run/Debug Configuration for the main class of the service, for example `vn.nitrogen.DeliveryApplication` (module `delivery`).
5. Set **Working directory** to the `nitrogen-backend` root so `.env.local` is loaded.
6. Set **Active profiles** to `web,local`. If the configuration has no such field, use the program argument `--spring.profiles.active=web,local`.
7. Run or Debug, then open Swagger UI.

`nitrogen-defaults.yml` (library `nitrogen-platform`) already has `spring.config.import: optional:file:.env.local[.properties]`; Spring loads the file when the working directory is right. The EnvFile plugin is not needed. Check the environment variables in the Run Configuration in case they override the local configuration.

If the Maven panel is empty, check that `pom.xml` is not under **Maven → Ignored Files**, then reload the Maven project.

## Database and migrations

### Connecting from DataGrip / DBeaver

Create a PostgreSQL data source with the values from `.env.local`:

| Field | Local default |
|---|---|
| Host | `localhost` |
| Port | `5432` |
| Database | `learner_db`, `authoring_db`, `delivery_db`, `notification_db` |
| User | `nitrogen` (superuser, sees every database); `<service>_app` to see exactly what the service can do |
| Password | `nitrogen` |
| JDBC URL | `jdbc:postgresql://localhost:5432/<service>_db` |

Click **Test Connection**, then select the business schemas and `flyway_history` to show their tables. PostgreSQL does not need to be installed on the host.

You can open `psql` inside the container with the sample credentials:

```bash
docker compose --env-file .env.local -f compose.local.yml exec postgres \
  psql -U nitrogen -d delivery_db
```

### How Flyway works

On startup with `local` or `dev`, Flyway applies missing migrations before Hibernate validates the mapping. In `prod`, Flyway is disabled in the application; the deployment process must run migrations separately before the rollout.

```mermaid
sequenceDiagram
    participant Dev as Developer
    participant App as Spring Boot
    participant Flyway
    participant DB as PostgreSQL
    Dev->>App: Start with web,local
    App->>Flyway: Check migrations
    Flyway->>DB: Validate history
    Flyway->>DB: Apply missing migrations
    Flyway->>DB: Write flyway_schema_history
    App->>DB: Hibernate validates mapping
    App-->>Dev: Ready
```

Naming for new files:

```text
services/<service>/src/main/resources/db/migration/<module>/V<yyyyMMddHHmm>__<module>_<description>.sql
libs/nitrogen-platform/src/main/resources/db/migration/integration/...   # runs in every service database
```

- Each service has its own Flyway history in its own database. A migration must not reference another service's schema (checked by each service's `FlywayMigrationOwnershipTest`).
- Versions must be unique across the repository (the `integration` migrations run alongside every service's migrations); watch for duplicate versions when several branches add migrations.
- Never edit a migration that has run in a shared environment; add a new one.
- Keep `spring.flyway.locations=classpath:db/migration` so the module folders are scanned.
- Never use `ddl-auto=update` in place of migrations.
- When a change affects data, test both a fresh database and an upgrade from the old schema.

Check the history after the application starts:

```sql
SELECT installed_rank, version, description, script, installed_on, success
FROM flyway_history.flyway_schema_history
ORDER BY installed_rank;
```

## Swagger and API checks

```bash
curl -fsS http://localhost:8081/actuator/health/liveness
curl -fsS http://localhost:8081/actuator/health/readiness
curl -fsS http://localhost:8081/v3/api-docs
```

The health endpoints return JSON with `"status":"UP"` when the matching components are ready. Readiness checks application state and the database. The smoke script also checks RabbitMQ, Flyway history, the replica tables and active consumers on the three account queues.

Replace `8081` with the port of the service you are checking. Open [Swagger UI of learner](http://localhost:8081/swagger-ui.html) to browse endpoints, requests and responses. The contract is stored in `contracts/openapi/nitrogen-api.yaml`.

With the `local` profile, each service already has JWT resource-server settings. The issuer is `http://localhost:8180/realms/nitrogen`. Host processes also fetch JWKS from `localhost:8180`, and Compose services fetch them from `keycloak:8080` on the Docker network. Health, info, Prometheus, Swagger and the two learner registration endpoints are public. See [authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).

Classes in the `api` package are internal Java facades between modules; HTTP endpoints live in the `web` package. Not every module API appears in Swagger.

## Configuration and profiles

Each service is one artifact that combines a **role profile** with an **environment profile**. Configuration shared by the services lives in `libs/nitrogen-platform/src/main/resources/nitrogen-defaults.yml`:

| Profile | Meaning |
|---|---|
| `web` | Runs the HTTP API and scheduler; pulls in `core` |
| `worker` | Runs RabbitMQ listeners and Actuator on the configured worker port. Compose runs account-event workers for authoring (`9082`), delivery (`9083`) and notification (`9084`) without publishing these ports on the host. |
| `local` | Local connection defaults, Flyway on, tracing off by default |
| `dev` | Endpoints and credentials from environment variables, Flyway on |
| `prod` | Secrets from the deployment environment, Flyway off, Hibernate `validate` |

Examples: `web,local`, `worker,dev`, `web,prod`. A Git branch named `dev` does not activate the Spring `dev` profile.

Run the worker role on the host, with `.env.local` and the infrastructure ready:

```bash
SPRING_PROFILES_ACTIVE=worker,local ./scripts/run-web-dev.sh delivery
```

Profiles select process responsibilities; enable only required consumers and monitor health checks and logs.

Variables you commonly adjust:

| Group | Variables |
|---|---|
| Database | `NITROGEN_DB_URL`, `NITROGEN_DB_USER`, `NITROGEN_DB_PASSWORD`, `NITROGEN_DB_MIGRATION_USER`, `NITROGEN_DB_MIGRATION_PASSWORD`, `NITROGEN_DB_POOL_SIZE` |
| RabbitMQ | `NITROGEN_RABBIT_HOST`, `NITROGEN_RABBIT_PORT`, `NITROGEN_RABBIT_USER`, `NITROGEN_RABBIT_PASSWORD` |
| Local HTTP | `NITROGEN_WEB_PORT`, `NITROGEN_RABBIT_MANAGEMENT_PORT` |
| Logs / version | `NITROGEN_LOG_LEVEL`, `NITROGEN_APPLICATION_VERSION`, `NITROGEN_ENVIRONMENT` |
| Tracing | `NITROGEN_TRACING_ENABLED`, `NITROGEN_TRACING_SAMPLING_PROBABILITY`, `NITROGEN_OTLP_ENDPOINT` |

Compose fixes the PostgreSQL host port `5432` and AMQP `5672`; changing the application's connection variables does not change these port mappings. Local bootstrap does not need MinIO/S3 or an observability stack; they are not in `compose.local.yml`.

See [environment and secrets]({{ '/en/admin/environment-and-secrets.html' | relative_url }}) and [observability]({{ '/en/admin/observability.html' | relative_url }}) for the full details. Never put `.env.local`, tokens, private keys or shared-environment passwords in Git.

## OIDC authentication with Keycloak

Nitrogen uses Keycloak as its OpenID Connect Provider and Spring Security OAuth2 Resource Server to validate access tokens. See [ADR 0005]({{ '/en/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}) for identity mapping, audiences, and authorization policy.

### Start Keycloak

After configuring `.env.local` and PostgreSQL:

```bash
docker compose --env-file .env.local -f compose.local.yml up -d keycloak
curl --retry 10 --retry-connrefused -fsS http://localhost:8180/realms/nitrogen/.well-known/openid-configuration
```

The administration console is at `http://localhost:8180`, with administrator credentials sourced from `NITROGEN_KEYCLOAK_ADMIN_*`. The `nitrogen` realm is imported from `infra/keycloak/realms/` during initialization. **Import does not overwrite an existing realm**; apply configuration changes through Keycloak administration rather than resetting a persistent volume.

### Configure account replica clients

In the Keycloak Admin Console, open the `nitrogen` realm and copy each client’s secret from **Clients → Credentials** into the matching entry in `.env.local`.

| Client | Local variable |
|---|---|
| `authoring-service` | `NITROGEN_AUTHORING_SERVICE_CLIENT_SECRET` |
| `delivery-service` | `NITROGEN_DELIVERY_SERVICE_CLIENT_SECRET` |
| `notification-service` | `NITROGEN_NOTIFICATION_SERVICE_CLIENT_SECRET` |

Reload the affected host process or run `docker compose --env-file .env.local -f compose.local.yml up -d authoring delivery notification` to apply the changes to the running stack. Each web process uses its secret to obtain an `accounts:read` token for learner when it needs to fill or refresh its replica. A missing secret can cause `503 SERVICE_UNAVAILABLE` for users whose replica entry is missing or stale.

### Client for the Keycloak Admin API {#keycloak-admin-client}

Learner locks accounts and assigns roles through the `learner-service` client. Copy its secret into `NITROGEN_LEARNER_SERVICE_CLIENT_SECRET` in `.env.local`. Without it, account administration returns 503.

Keycloak reads the realm file only when the realm does not exist yet. To bring an existing realm up to date, run the script below. It only reports differences until you add `--apply`, and never touches users, client secrets or SMTP.

```bash
KEYCLOAK_ADMIN_USERNAME=... KEYCLOAK_ADMIN_PASSWORD=... scripts/keycloak-apply.py
```

After that, `TEACHER` and `ADMIN` accounts must set up a one-time code at their next sign-in.

### User access token and profile

Public client `nitrogen-web` uses Authorization Code with **PKCE S256** and redirects to `http://localhost:5173/auth/callback`. Run a web client or OIDC callback listener there to exchange the code and `code_verifier` for an access token.

The realm requires verified email. It points to `mailpit:1025` for SMTP, and the Compose file has no Mailpit service. To exercise email verification, configure an SMTP server reachable from Keycloak. For a local API check, create a test user with an email and mark it verified in the Keycloak Admin Console, then sign in as that user.

With the access token in the shell variable `TOKEN`, call learner first and then delivery:

```bash
curl -fsS -H "Authorization: Bearer $TOKEN" \
  http://localhost:8081/api/v1/me

curl -fsS -H "Authorization: Bearer $TOKEN" \
  http://localhost:8083/api/v1/practice-attempts

curl -i http://localhost:8083/api/v1/practice-attempts
```

The first request creates or reads the profile. Both authenticated requests return `200` on success. The last request returns `401` because it has no token.

### Service access token — Client Credentials

Find the `delivery-service` secret in Keycloak Admin Console → realm `nitrogen` → Clients → Credentials. Read it into a shell variable and request `accounts:read` explicitly:

```bash
read -s CLIENT_SECRET; echo
SERVICE_TOKEN="$(
  curl -fsS -X POST \
    http://localhost:8180/realms/nitrogen/protocol/openid-connect/token \
    -d grant_type=client_credentials \
    -d client_id=delivery-service \
    -d scope=accounts:read \
    --data-urlencode "client_secret=$CLIENT_SECRET" |
    jq -r '.access_token'
)"
```

Use the token to request the first page of learner account state:

```bash
curl -fsS -H "Authorization: Bearer $SERVICE_TOKEN" \
  'http://localhost:8081/internal/v1/accounts?limit=1'
unset CLIENT_SECRET SERVICE_TOKEN
```

Learner checks `aud=nitrogen-learner-internal`, `azp=delivery-service`, `nitrogen_principal_type=service` and the `accounts:read` scope. A successful response contains `items` and `nextCursor`. See `contracts/openapi/learner-internal-api.yaml`.

### Authentication troubleshooting

| HTTP / symptom | What to check |
|---|---|
| `401 UNAUTHENTICATED` after expiry | Obtain a new access token |
| `401 invalid_token` | Signature, issuer, audience, `typ`, `azp`, expiry |
| `403 ACCESS_DENIED` | Missing role, scope or resource ownership |
| `503` | Trusted account state unavailable; inspect AccountResolver |
| `404` | Incorrect route; check Swagger or `/v3/api-docs` |
| Missing scope/claim | Client-scope and protocol-mapper settings in the realm |

Never include access tokens or client secrets in public issues, logs or documentation. See [Authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}).
