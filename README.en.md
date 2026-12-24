# Nitrogen Backend

**English** · [Tiếng Việt](README.md)

Server of a learning and exam-preparation platform for Vietnamese high school chemistry (THPT). This Maven multi-module repository contains **learner, authoring, delivery and notification** (see ADR 0004). Each service is a Spring Boot application with its own database. The local Compose stack includes Keycloak for sign-in and token issuance.

[Documentation](documentation/docs/en/index.md) · [Architecture](documentation/docs/en/developer/architecture/overview.md) · [Local setup/IntelliJ](documentation/docs/en/developer/setup.md) · [Development process](documentation/docs/en/developer/development-process.md) · [CI](.github/workflows/ci.yml)

## Services

| Service | Web / worker | Local database | Scope |
|---|---|---|---|
| learner | 8081 / 9081 | learner_db | Accounts/profiles, audit/security events, progress, flashcards |
| authoring | 8082 / 9082 | authoring_db | Curriculum, chemistry, content, assessment, examination, simulation |
| delivery | 8083 / 9083 | delivery_db | Practice: attempts, answers and grading data |
| notification | 8084 / 9084 | notification_db | Consumes account events to maintain a local account replica |

After signing in with Keycloak, the web client calls learner’s `GET /api/v1/me` to create or read the user profile. Delivery provides owner-only APIs to create and read practice attempts. Authoring stores curricula and validates curriculum trees. See [authentication and authorization](documentation/docs/en/developer/security/authentication-and-authorization.md) for token and account-state checks.

## Layout

```text
nitrogen-backend/
├── pom.xml                        # Parent/aggregator
├── libs/
│   ├── nitrogen-common/
│   ├── nitrogen-platform/         # Shared configuration, integration/outbox, security
│   ├── nitrogen-account-replica/  # Local copy of learner accounts (replica module)
│   └── nitrogen-test-support/
├── services/
│   ├── learner/
│   ├── authoring/
│   ├── delivery/
│   └── notification/
├── contracts/                     # OpenAPI and JSON Schema
├── documentation/
│   ├── docs/vi/                   # Vietnamese: about/, developer/, admin/
│   ├── docs/en/                   # English, same structure
│   ├── _data/sidebar_*.yml        # Navigation per audience and language
│   └── README.md                  # Building and maintaining the website
├── scripts/                       # Local workflow and PostgreSQL init
├── compose.local.yml
└── Dockerfile                     # --build-arg SERVICE=<service>
```

Java 21, Spring Boot 4.1.1, Maven Wrapper, PostgreSQL, Flyway and RabbitMQ. Spring Modulith/ArchUnit check module boundaries inside each service. Each database has its own integration/outbox tables from the platform library; there is no Maven dependency between services.

## Run and test

After configuring the environment as described in [setup](documentation/docs/en/developer/setup.md):

```bash
# Start PostgreSQL, RabbitMQ, the backend services and account-event workers.
./scripts/local-up.sh

# Or run one service on the host, once the infrastructure is ready and the port is free.
./scripts/run-web-dev.sh delivery

# Tests that do not need Docker.
./mvnw test -Pno-docker
```

Do not run both at the same time for the same service/port. See [testing and release](documentation/docs/en/developer/testing-and-release.md) for full verify/coverage, and [troubleshooting](documentation/docs/en/admin/troubleshooting.md) when something fails.

## Documentation and contracts

- [Service/module ownership](documentation/docs/en/developer/architecture/module-ownership.md)
- [Coding conventions](documentation/docs/en/developer/guidelines/coding-conventions.md) and [review checklist](documentation/docs/en/developer/guidelines/review-checklist.md)
- [Architecture decisions (ADR)](documentation/docs/en/developer/decisions/index.md), including [ADR 0004](documentation/docs/en/developer/decisions/0004-microservice-split.md), the decision to split into services
- [Practice module (delivery)](documentation/docs/en/developer/services/practice.md) and the [glossary](documentation/docs/en/developer/glossary.md)
- [Environment/secrets](documentation/docs/en/admin/environment-and-secrets.md) and [observability](documentation/docs/en/admin/observability.md)
- [Public OpenAPI](contracts/openapi/nitrogen-api.yaml), [Learner internal OpenAPI](contracts/openapi/learner-internal-api.yaml), [JSON Schema](contracts/json-schema/), [contract changelog](contracts/CHANGELOG.md)

Update the documentation in the same PR as the code. Implementation status is checked against `services/`, `libs/`, migrations and tests of the current branch.

The documentation is organized by audience, following Artemis, and exists in Vietnamese and English. See [how to build the website](documentation/README.md) and [writing documentation](documentation/docs/en/developer/guidelines/documentation.md).
