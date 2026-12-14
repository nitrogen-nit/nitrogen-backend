---
layout: default
permalink: /en/developer/services/practice.html
title: "Practice: attempts and grading data"
last_reviewed: 2026-12-15
lang: en
ref: developer/services/practice
---

# Practice: attempts and grading data

The `practice` module is the only business module of `delivery` (port 8083, database `delivery_db`). It holds attempts, question snapshots, answers and grading history. API specification: `contracts/openapi/nitrogen-api.yaml`, tag `practice-attempts`.

## API

| Method and path | Behavior |
|---|---|
| `POST /api/v1/practice-attempts` | Starts a new attempt for the caller, returns `201` with a `Location` header |
| `GET /api/v1/practice-attempts?limit=20` | Up to 20 of the caller's most recent attempts, newest first |
| `GET /api/v1/practice-attempts/{attemptId}` | Reads one attempt by id |

The caller comes from `AuthenticatedUser.id`, never from the body.

> **Security limitation:** `GET /{attemptId}` does not check that the attempt belongs to the caller, so anyone with a valid token who knows an id can read another user's attempt. The service must filter by both `attemptId` and `userId` and return `404` when they do not match.

## Starting an attempt

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant W as PracticeAttemptController
    participant S as PracticeAttemptService
    participant DB as delivery_db
    C->>W: POST attemptKind, originType, originId, idempotencyKey?
    W->>S: start(userId, request)
    S->>DB: Find by (userId, idempotencyKey)
    alt Already exists
        S-->>W: Existing attempt
    else Not found
        S->>DB: IN_PROGRESS attempt for the same origin?
        S->>DB: INSERT, attemptNo = attempts for this origin + 1
        S-->>W: New attempt
    end
    W-->>C: 201 + Location
```

- An `IN_PROGRESS` attempt already exists for the same `originType`/`originId` → `409 ATTEMPT_ACTIVE_EXISTS`.
- Two concurrent requests: a unique index blocks the second row; the service re-reads by `idempotencyKey` or returns `409`.
- `originId` is not validated; any check must go through authoring's events or HTTP API, never authoring's database.

A new attempt is always `status = IN_PROGRESS`, `gradingStatus = NOT_REQUIRED`; no API moves it to another state.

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

Open points in the migration are marked `TODO(BL-xx)`.

## Tests

| Test | Covers |
|---|---|
| `PracticeAttemptServiceTest` | Idempotency, active attempt, `attemptNo` |
| `PracticeAttemptWebIntegrationTest` | The API over HTTP with a real database |
| `JsonSchemaContractTest` | JSON Schemas under `contracts/` |
| `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest` | Migrations on an empty database, writing only the module's schema |
| `ModularityTest`, `PracticeArchitectureTest` | Module boundaries, architecture rules |
