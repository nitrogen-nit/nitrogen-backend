---
layout: default
permalink: /en/developer/services/practice.html
title: "Practice: attempts and grading data"
last_reviewed: 2026-12-09
lang: en
ref: developer/services/practice
---

# Practice: attempts and grading data

The `practice` module is the only business module of `learning-runtime` (web port 8083, database `runtime_db`). It holds learners' attempts, question snapshots, answers and grading history.

> **Status:** the APIs to start and read attempts exist. Submitting, autosaving answers, grading and per-topic results have schema only, no code yet.

## Current API

| Method and path | Behavior | Source of `userId` |
|---|---|---|
| `POST /api/v1/practice-attempts` | Starts a new attempt, returns `201` with a `Location` header | Token subject |
| `GET /api/v1/practice-attempts?limit=20` | Up to 20 of the caller's most recent attempts, newest first | Token subject |
| `GET /api/v1/practice-attempts/{attemptId}` | Reads one attempt by id | Not checked |

The full specification is in `contracts/openapi/nitrogen-api.yaml`, tag `practice-attempts`.

> **Security limitation:** `GET /{attemptId}` does not check that the attempt belongs to the caller, so anyone with a valid token who knows an id can read another user's attempt (IDOR). Before using it with real data, the service must filter by both `attemptId` and the caller's `userId` and return `404` when they do not match.

### Starting an attempt

Body of `StartPracticeAttemptRequest`:

| Field | Required | Values |
|---|---|---|
| `attemptKind` | Yes | `TOPIC_PRACTICE`, `EXAM_PRACTICE`, `REVIEW` |
| `originType` | Yes | `CURRICULUM_NODE`, `EXAM_VARIANT`, `CUSTOM_SET` |
| `originId` | Yes | UUID of the origin (curriculum node, exam variant, custom set) |
| `idempotencyKey` | No | At most 100 characters |
| `deadlineAt` | No | Time limit, used for mock exams |

`PracticeAttemptService.start` applies these rules:

1. Sending the same `idempotencyKey` again for the same user returns the existing attempt instead of creating a new one.
2. Each user has at most one `IN_PROGRESS` attempt per `originType`/`originId` pair. Starting another returns `409` with code `ATTEMPT_ACTIVE_EXISTS`.
3. `attemptNo` is the number of the user's existing attempts for that origin plus one.
4. When two requests arrive at the same time, a unique index in the database rejects the second row; the service reads back by `idempotencyKey` or returns `409`.

`originId` is not validated yet: learning-runtime trusts the value the client sends. Under ADR 0004, a future check must go through content's events or HTTP API, never through content's database.

## Attempt state

| Field | Values |
|---|---|
| `status` | `IN_PROGRESS`, `SUBMITTED`, `COMPLETED`, `EXPIRED`, `CANCELLED` |
| `gradingStatus` | `NOT_REQUIRED`, `PENDING_AUTO`, `PENDING_MANUAL`, `PARTIALLY_GRADED`, `GRADED`, `FAILED` |
| `scoreFinal` | `true` when the score is settled and no grading run is still running |

A new attempt is always `IN_PROGRESS` / `NOT_REQUIRED`. No code moves it to another state yet.

## Data

Migrations live in `services/learning-runtime/src/main/resources/db/migration/practice/`. Every foreign key stays inside the `practice` schema; references to other services are UUID columns without foreign keys.

```mermaid
erDiagram
  practice_attempts ||--o{ attempt_items : "attempt_id"
  attempt_items ||--o| exercise_responses : "attempt_item_id"
  practice_attempts ||--o{ grading_runs : "attempt_id"
  grading_runs |o--o{ grading_runs : "supersedes_run_id"
  grading_runs ||--o{ attempt_topic_results : "grading_run_id, attempt_id"
```

| Table | Role | Logical references to other services |
|---|---|---|
| `practice_attempts` | Header and state of one attempt | `user_id` → identity (core), `origin_id` → content (service) |
| `attempt_items` | Question snapshot taken at start, so the score does not change when content gets a new version | `exercise_version_id`, `stimulus_version_id`, `assessment_item_id`, `scoring_policy_version_id` → content (service) |
| `exercise_responses` | Current answer per item, with `row_version` for autosave | |
| `grading_runs` | Grading, regrading and manual override history; `supersedes_run_id` points at the replaced run | |
| `attempt_topic_results` | Per-topic score of each grading run, the source for progress (core) | `topic_node_id` → content (service) |

Important indexes:

| Index | Purpose |
|---|---|
| `uk_attempt_active_origin` | One `IN_PROGRESS` attempt per user and origin |
| `uk_attempt_idempotency` | One attempt per user and `idempotency_key` |
| `uk_attempt_origin` | `attempt_no` is unique per user and origin |
| `idx_attempt_auto_submit` | Find attempts past `deadline_at` to submit automatically |
| `idx_attempt_pending_grading` | Find submitted attempts waiting for grading |

The migration also records open questions as `TODO(BL-xx)` labels, for example how to generate `run_number` safely when regrades run in parallel and what the `weight` column means. Resolve them before writing grading code.

## Talking to other services

Practice is the only module in learning-runtime, so it publishes no `api` facade. Other services get attempt data through HTTP or events, never through direct Java calls ([ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }})). The old facades (`PracticeAttemptQueryApi`, `PracticeGradingApi`, `AttemptTopicResultApi`) were removed because no module in the same process calls them anymore; when Progress needs per-topic results, the planned path is an event after each grading run.

## Tests

| Test | Covers |
|---|---|
| `PracticeAttemptServiceTest` | Idempotency, active attempt and `attemptNo` rules |
| `PracticeAttemptWebIntegrationTest` | The API over HTTP with a real database |
| `JsonSchemaContractTest` | JSON Schemas under `contracts/` are on the classpath, accept sample payloads and reject unknown fields |
| `MigrateFromEmptyDbTest`, `FlywayMigrationOwnershipTest` | Migrations run on an empty database and write only to the module's schema |
| `ModularityTest`, `PracticeArchitectureTest` | Module boundaries and architecture rules |
