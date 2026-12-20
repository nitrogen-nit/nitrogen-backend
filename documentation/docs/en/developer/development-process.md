---
layout: default
permalink: /en/developer/development-process.html
title: "Development process"
last_reviewed: 2026-12-21
lang: en
ref: developer/development-process
---

# Development process

This page follows a change from a Jira task to the `main` branch. The branch and commit conventions come from the repository's Git history; the job list comes from `.github/workflows/`.

```mermaid
sequenceDiagram
    participant D as Developer
    participant G as GitHub
    participant C as CI
    participant R as GHCR
    D->>G: PR feature → dev
    G->>C: Run checks
    C-->>G: CI result
    D->>G: PR dev → main
    G->>C: Build + Trivy
    C->>R: Publish image
```

## Pick up a task

Every change starts from a Jira task (space `NIT`). The task must have enough information to work without guessing: description, acceptance criteria, affected service and dependent tasks. If something is missing, add it in Jira before writing code. Move the task to **In Progress** when you start.

## Create a branch

Start from the latest `dev` with a clean working tree:

```bash
git switch dev
git pull --ff-only origin dev
git switch -c feat/nit-xxx-short-description
```

| Prefix | Use for | Example in the repository |
|---|---|---|
| `feat/` | A feature or behavior change | `feat/nit-70-outbox-publisher` |
| `fix/` | A bug fix | |
| `refactor/` | Structural change without behavior change | `refactor/microservice-repo-layout` |
| `docs/` | Documentation only | `docs/design-site-update` |
| `chore/`, `ci/`, `build/` | Tooling, pipeline, dependencies | |

Branch names are lowercase, contain the Jira key when the branch belongs to a task, and end with a short hyphenated description.

## Commit

Commits follow `NIT-xxx type(scope): description`, for example `NIT-70 feat(platform): publish outbox events with leases`. The Jira key comes first so Jira can link the commit.

- `type` follows Conventional Commits: `feat`, `fix`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`.
- `scope` is the module or library that changes, for example `identity`, `practice`, `platform`.
- Write the description in the imperative and say what the change does, not which files it touches.

Stage only the files of the task and read `git diff --cached` before committing. Never commit `.env.local`, secrets, `target/` directories or personal IDE settings.

## Check before opening a PR

Run the commands in [testing and release]({{ '/en/developer/testing-and-release.html' | relative_url }}), then review your own change with the [review checklist]({{ '/en/developer/guidelines/review-checklist.html' | relative_url }}). If the change touches an API, event, configuration, command or operating procedure, update the documentation (both languages) and the contracts in the same PR.

## Pull request

PRs target `dev`. Requirements:

- **Title** in the same form as commits: `NIT-xxx type(scope): description`.
- **Description** with the Jira task link, the main changes, how it was checked (commands run, sample requests) and which documentation changed.
- **Checklist** items ticked only once there is a real result, never in advance.
- **Size** small enough to review in one pass. Split a change with several independent goals into several PRs.

Merge with squash so each task is one commit on `dev`. After merging, move the Jira task to **Done** and delete the feature branch; keep `dev` and `main`.

## CI must be green

The source of truth is `.github/workflows/`. **The names in this table are actual workflow jobs**, not the obsolete `backend-*` job list. **Backend CI** (`ci.yml`) runs on PRs targeting `dev`/`main`, pushes to those branches, and manual dispatch.

| Actual job | Responsibility |
|---|---|
| `changes` | Run `scripts/ci/affected-modules.sh` to detect affected services and libraries. |
| `libs` | When libraries change: `./mvnw -pl "<libs>" -am verify spotless:check spotbugs:check`; upload reports. |
| `service (learner/authoring/delivery/notification)` | Matrix of affected services: install dependencies, `spotless:check`, `spotbugs:check`, `verify` (tests and Maven coverage checks), explicit observability tests; upload JAR and SBOM. |
| `repo-checks` | Root-level `./mvnw -N spotless:check`. |
| `sonar (service)` | Conditional SonarQube for affected services on pushes to `main`, same-repo PRs into `main`, or manual dispatch on `main`, after a successful `service` job. |
| `sonar-libs` | Conditional library SonarQube analysis, after `libs` succeeds. |
| `ci-result` | Aggregates the workflow job results. |

The current workflow **does not define** separate jobs `backend-format`, `backend-unit-test`, `backend-architecture-test`, `backend-integration-test`, `backend-observability-test`, `backend-migration-test`, `backend-build`, `backend-coverage`, or `backend-sonar`. The relevant checks run within `libs`/`service` and Maven lifecycle; do not misreport them as separate GitHub check names. An unaffected module being `skipped` is expected.

**Documentation** (`documentation.yml`) runs on PRs/pushes to `dev`/`main` when `documentation/**`, `README.md` or the workflow itself changes. It unit-tests the documentation checker, validates pages/sidebar/redirects and builds Jekyll. GitHub Pages is deployed only for non-PR runs on `main` following a successful build.

**Backend Container** (`publish-image.yml`) runs for PRs into `dev`/`main`, completed Backend CI runs on `main`, `v*.*.*` tags or manual dispatch. `changes` selects affected services; `backend-container (service)` creates JAR/SBOM and builds images, **pushing GHCR only on non-PR events**. A `workflow_run` publishes only after the triggering CI succeeds; tag and manual paths need independent verification. Conditional `deploy-dev` updates image digests in the GitOps infrastructure repository for successful eligible `main` builds with the necessary credentials; it is **not** a production deployment. `container-result` aggregates outcomes.

**A successful commit or push does not mean CI passed.** Check the actual GitHub Actions runs, particularly `ci-result`, `Documentation / build`, and `Backend Container` when applicable.

## Release

The recommended code workflow is feature PR → `dev` → `main`; documentation-only changes can use the direct-to-`main` exception below. When `dev` is release-ready, open `dev → main`, verify CI and merge. **Backend Container** may publish immutable `sha-<git SHA>` images to `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`; a version tag may additionally use `v*.*.*`.

**Image publication is not deployment.** Verify the DEV GitOps manifest update is eligible and points to the right build; other environments require separate DB migrations, runtime secrets, rollout and health checks. A tag/manual build is not evidence that Backend CI passed unless corresponding checks have been verified.

## Definition of Done

A task moves to **Done** only when:

1. Code and tests (unit; Testcontainers when touching the database or broker) are green in CI.
2. Spring Modulith and ArchUnit are green.
3. The OpenAPI or JSON Schema contract is updated when an API or event changes, with an entry in `contracts/CHANGELOG.md`.
4. Migrations are new files; no applied migration is edited.
5. Documentation (Vietnamese and English) and ADRs are updated when behavior, configuration or a decision changes.
6. The change was self-reviewed against the review checklist and has a manual way to check it.

## Adding a module

Declare `@ApplicationModule` and `allowedDependencies`, publish packages with `@NamedInterface`, add migrations under the module's folder and the matching architecture tests. Update the ownership table in [module ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}). If the module belongs to a new service or changes a service boundary, write an ADR first, following [architecture decisions]({{ '/en/developer/decisions/index.html' | relative_url }}).

## Identity workflow and documentation-only direct-to-main exception

Per [ADR 0005]({{ '/en/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}), dependency order is **NIT-195 → NIT-197 → NIT-198/NIT-177** (API contract/controller and JIT provisioning/outbox coordinated). Keycloak `sub` must not replace `identity.users.id`; never auto-link legacy accounts by email.

1. Read **Objective, Functional Requirements, Acceptance Criteria, Dependencies** in Jira. Distinguish local evidence from staging and database migration requirements.
2. Write **new Flyway migration files** for schema changes; update API/event contracts and `contracts/CHANGELOG.md` when relevant.
3. Test JWTs using **real documented Swagger routes**. Include valid, missing, expired, wrong-audience and insufficient-role/scope cases; distinguish `401`, `403`, and `503`.
4. NIT-197/NIT-177 require PostgreSQL/Testcontainers integration tests for UUID preservation, unique `(iss,sub)`, concurrency, idempotency and atomic outbox behavior.
5. Attach commit links, commands and test evidence to Jira before marking a task Done.

**Project-owner exception:** standalone `documentation/**` edits may be **committed directly to `main`**. Feature → `dev` → `main` remains recommended for code, schema or security changes; do not use this exception to bypass security review or tests.

```bash
git switch main
git pull --ff-only origin main
git status --short
# Stage only task-related documentation files
git add documentation/docs/vi/developer/setup.md documentation/docs/en/developer/setup.md
git diff --cached --check
git diff --cached
git commit -m "NIT-195 docs(developer): update local setup guidance"
git push origin main
```

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

Check **blank lines before Markdown tables**, front matter/permalinks, bilingual references and Mermaid diagrams. Verify the **Documentation** GitHub Actions run before declaring completion.
