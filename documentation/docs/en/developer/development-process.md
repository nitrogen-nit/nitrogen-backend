---
layout: default
permalink: /en/developer/development-process.html
title: "Development process"
last_reviewed: 2026-12-09
lang: en
ref: developer/development-process
---

# Development process

This page follows a change from a Jira task to the `main` branch. The branch and commit conventions come from the repository's Git history; the job list comes from `.github/workflows/`.

```mermaid
flowchart LR
    Jira[Task NIT-xxx] --> Feature[feat/nit-xxx-description]
    Feature --> Local[Local tests + self review]
    Local --> PR[PR feature → dev]
    PR --> CI[CI + review]
    CI --> Dev[Squash merge into dev]
    Dev --> Release[PR dev → main]
    Release --> Main[Merge main]
    Main --> Image[Build image + Trivy + GHCR]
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

The **Backend CI** workflow runs on PRs into `dev`/`main`, on pushes to `dev`/`main` and on manual dispatch:

| Job | Checks |
|---|---|
| `backend-format` | Spotless and static analysis |
| `backend-unit-test` | Unit tests |
| `backend-architecture-test` | Spring Modulith and ArchUnit |
| `backend-integration-test` | Integration tests with Testcontainers |
| `backend-observability-test` | Observability contract tests |
| `backend-migration-test` | Flyway on an empty PostgreSQL |
| `backend-build` | JAR and SBOM for each service |
| `backend-coverage` | All tests and the JaCoCo thresholds (`./mvnw verify`) |
| `backend-sonar` | SonarQube Cloud, only for PRs into `main` and pushes to `main` (Free plan limit) |

The **Documentation** workflow runs when `documentation/`, `README.md` or the workflow itself changes; it checks sidebars, permalinks, links and translations, and builds Jekyll. The container workflow (`publish-image.yml`) builds and scans images on PRs; it publishes to GHCR only after Backend CI succeeds on `main`, from a `v*.*.*` tag or on manual dispatch.

## Release

When `dev` is ready for a release, open a PR `dev → main`. After the merge, the container workflow can publish images tagged by SHA to `ghcr.io/nitrogen-nit/nitrogen-backend/<service>`. Publishing an image is not deploying it: production still needs a separate migration step, runtime secrets, a rollout and health checks. The tag and manual paths do not guarantee that the commit passed Backend CI, so release only verified commits.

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
