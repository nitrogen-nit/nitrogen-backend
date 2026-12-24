---
layout: default
permalink: /en/developer/services/practice.html
title: "Practice: attempts and grading data"
last_reviewed: 2026-12-21
lang: en
ref: developer/services/practice
---

# Practice: attempts and grading data

The `practice` module is the business module of `delivery` (port 8083, database `delivery_db`). It holds attempts, question snapshots, answers and grading history. API specification: `contracts/openapi/nitrogen-api.yaml`, tag `practice-attempts`.

## API

| Method and path | Behavior |
|---|---|
| `POST /api/v1/practice-attempts` | Starts a new attempt for the caller, returns `201` with a `Location` header |
| `GET /api/v1/practice-attempts?limit=20` | Up to 20 of the caller's most recent attempts, newest first |
| `GET /api/v1/practice-attempts/{attemptId}` | Reads one attempt by id |

The caller comes from `AuthenticatedUser.id`, never from the body.

> **Security requirement:** Every attempt lookup by ID must be scoped by both `attemptId` and the authenticated principal's `userId`. Never trust a caller-supplied user ID; return `404` for resources not owned by the caller.

## Starting an attempt

```mermaid
sequenceDiagram
    participant C as Client
    participant W as Controller
    participant S as Practice service
    participant DB as delivery_db
    C->>W: POST attempt
    W->>S: start(userId, request)
    S->>DB: Find prior request
    alt Already exists
        S-->>W: Existing attempt
    else Not found
        S->>DB: Check active attempt
        S->>DB: Insert attempt
        S-->>W: New attempt
    end
    W-->>C: 201 + Location
```

- An `IN_PROGRESS` attempt already exists for the same `originType`/`originId` → `409 ATTEMPT_ACTIVE_EXISTS`.
- Two concurrent requests: a unique index blocks the second row; the service re-reads by `idempotencyKey` or returns `409`.
- Validate `originId` through authoring-owned events or HTTP contracts, never by querying authoring's database.

New attempts use `status = IN_PROGRESS` and `gradingStatus = NOT_REQUIRED`; subsequent transitions follow the corresponding use case and event contract.

## Data

Migrations live in `services/delivery/src/main/resources/db/migration/practice/`. Foreign keys stay inside the `practice` schema; references to other services are UUID columns without foreign keys.

The database diagram per service is in [system design]({{ '/en/developer/architecture/overview.html' | relative_url }}#data-model).

| Table | Role |
|---|---|
| `practice_attempts` | Attempt header and state; `user_id` → learner, `origin_id` → authoring |
| `attempt_items` | Question snapshot taken at start, so the score does not change when content gets a new version |
| `exercise_responses` | Current answer per item, with `row_version` for autosave |
| `grading_runs` | Grading, regrading and manual override history |
| `attempt_topic_results` | Per-topic score of each grading run |

Migration and versioning conventions are documented in [Local setup]({{ '/en/developer/setup.html' | relative_url }}#database-and-migrations).

## Account replica (`replica` module)

Delivery recognises the caller from `replica.known_users`; see [Account replica]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}#account-replica).

## Tests

| Test | Covers |
|---|---|
| `PracticeAttemptServiceTest` | Idempotency, active attempt, `attemptNo` |
| `PracticeAttemptWebIntegrationTest` | The API over HTTP with a real database |
| `JsonSchemaContractTest` | JSON Schemas under `contracts/` |
| `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest` | Migrations on an empty database, writing only the module's schema |
| `ModularityTest`, `PracticeArchitectureTest` | Module boundaries, architecture rules |
