---
layout: default
permalink: /en/developer/glossary.html
title: "Glossary"
last_reviewed: 2026-12-09
lang: en
ref: developer/glossary
---

# Glossary

Shared vocabulary for code, documentation, Jira tasks and reviews. When a word has a name in the code, use exactly that name (enum, table, class) so readers can find it in the repository. Terms marked *(planned)* have no code yet.

## Exams and content

| Term | Meaning |
|---|---|
| THPT | The Vietnamese national high school graduation exam. Since 2025 the chemistry paper has three parts: multiple choice, true/false and short answer. |
| HSA | The aptitude test of Vietnam National University, Hanoi. |
| TSA | The thinking skills assessment of Hanoi University of Science and Technology. |
| Curriculum node | A node in the curriculum tree: grade, chapter, lesson or topic. A value of `OriginType` (`CURRICULUM_NODE`). |
| Exercise | One question. Content, answer and solution live in an immutable *exercise version*. |
| Stimulus | Shared reading material for a group of questions, common in HSA/TSA. *(planned)* |
| Exam variant | One concrete exam code with a fixed question and option order. A value of `OriginType` (`EXAM_VARIANT`). |
| Custom set | A set of questions picked by a learner or teacher (`CUSTOM_SET`). |
| Scoring policy | Versioned rules that turn grading results into points. *(planned)* |

## Practice and grading

| Term | Meaning |
|---|---|
| Attempt | One user's run at one origin (`practice_attempts`). |
| Attempt kind | Type of attempt: `TOPIC_PRACTICE`, `EXAM_PRACTICE`, `REVIEW`. |
| Origin | What the attempt comes from: `originType` + `originId`. |
| Attempt item | A snapshot of one question in the attempt, taken at start so the score does not change when content gets a new version (`attempt_items`). |
| Response | The current answer for an attempt item (`exercise_responses`). |
| Grading run | One grading pass over an attempt: automatic grading, regrading or a manual override (`grading_runs`). A newer run replaces an older one through `supersedes_run_id`. |
| Topic result | Per-topic score produced by a grading run; the data source for Progress (`attempt_topic_results`). |
| Score final | The score is settled and no grading run is still running (`score_final`). |

## Architecture

| Term | Meaning |
|---|---|
| Service | An independently deployed Spring Boot application under `services/` with its own database. Currently core, content and learning-runtime (plan v3 names; notification comes later). |
| Module | A business package inside a service (`vn.nitrogen.<module>`) that owns one PostgreSQL schema. Its boundaries are checked by Spring Modulith and ArchUnit. |
| Facade | A class in a module's `api` package that implements `ModuleApi`. Only other modules in the same service may call it. |
| Named interface | A package a module publishes to other modules (`api`, `dto`, `events`), declared with `@NamedInterface`. |
| Module reference | A UUID column pointing at data of another module or service, without a foreign key; marked with `@ModuleReference`. |
| Shared library | A library under `libs/`: `nitrogen-common`, `nitrogen-platform`, `nitrogen-test-support`. Services depend only on libraries, never on each other. |
| Outbox | Table `integration.outbox_events`: events are written in the same transaction as business data, then the publisher sends them to RabbitMQ. |
| Lease | The period during which one publisher holds the right to send an outbox row, so two publishers never send the same event. |
| Processed message | A row in `integration.processed_messages` that lets a consumer skip messages it already handled (idempotent consumer). |
| Message contract | The JSON Schema of an event, named `<service>.<event>.v<version>`, for example `identity.user-registered.v1`. |
| Idempotency key | A key sent by the client so a repeated request does not create a new record. |
| Correlation ID | An id attached to every log line of a request, so a request can be traced across services. |

## Operations

| Term | Meaning |
|---|---|
| `web` profile | The role that serves the HTTP API. |
| `worker` profile | The role that runs background jobs; runs separately from `web`. |
| `core` profile | Switched on together with `web` and `worker` (profile group); holds the business services and facades used in both roles. |
| `local`, `dev`, `prod` profiles | Runtime environments; see [environment and secrets]({{ '/en/admin/environment-and-secrets.html' | relative_url }}). |
| `nitrogen-defaults.yml` | Shared configuration in `nitrogen-platform`, imported by every service. |
