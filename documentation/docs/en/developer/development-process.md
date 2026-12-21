---
layout: default
permalink: /en/developer/development-process.html
title: "Development process"
last_reviewed: 2026-12-21
lang: en
ref: developer/development-process
---

# Development process

A contribution guide for Nitrogen, from a proposed change to tests, code review and release. Start with [Local setup]({{ '/en/developer/setup.html' | relative_url }}) and [Coding conventions]({{ '/en/developer/guidelines/coding-conventions.html' | relative_url }}).

## Plan the change

1. State the problem, goal, expected behavior, affected services and dependencies. Discuss major features through a GitHub Issue or Discussion before implementation.
2. Review related APIs, event contracts, migrations and architectural decisions; avoid direct service-to-service dependencies.
3. Propose an [ADR]({{ '/en/developer/decisions/index.html' | relative_url }}) for significant architectural decisions.

## Branches and commits

Start from the current integration branch `dev` and create a focused branch:

```bash
git switch dev
git pull --ff-only origin dev
git switch -c feat/short-description
```

| Prefix | Purpose |
|---|---|
| `feat/` | Feature |
| `fix/` | Bug fix |
| `refactor/` | Structural change without behavior change |
| `docs/` | Documentation |
| `test/` | Tests |
| `build/`, `ci/`, `chore/` | Build, pipeline and maintenance |

Use [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), such as `feat(identity): validate external account mapping` or `docs(developer): explain local OIDC setup`. Reference related issues in **PR descriptions** rather than embedding tracker identifiers in evergreen developer docs.

```bash
git status --short
git add path/to/changed-file
git diff --cached --check
git diff --cached
git commit -m "feat(identity): validate external account mapping"
```

Never commit credentials, `.env.local`, tokens, private keys, `target/` or personal IDE configuration.

## Implement and test

- Respect the [architecture]({{ '/en/developer/architecture/overview.html' | relative_url }}) and ownership boundaries. Each service owns its database; communicate over HTTP or messaging.
- Introduce **new Flyway migrations** for schema changes, without editing previously applied migrations. Test fresh installs and upgrades when data is affected.
- For API or event changes, update OpenAPI/JSON Schema in `contracts/`, fixtures and `contracts/CHANGELOG.md`.
- Add unit, integration and architecture tests; use Testcontainers with PostgreSQL/RabbitMQ when needed.
- Update **English and Vietnamese** documentation whenever public behavior, contracts or configuration change.

Run the applicable checks in [Testing and release]({{ '/en/developer/testing-and-release.html' | relative_url }}) and review your work against the [Review checklist]({{ '/en/developer/guidelines/review-checklist.html' | relative_url }}).

## Pull requests and review

The default contribution path is **feature → `dev`**. Describe the problem, approach, affected contracts/schema/events, reproduction steps, test evidence and documentation updates. Keep PRs focused and unrelated refactors separate. Squash/merge only after required checks and review pass.

**Maintainer exception:** standalone documentation may be pushed directly to `main` where repository permissions and rules allow, after documentation checks. This does not apply to authentication code, migrations or product behavior. External contributors should use pull requests.

## CI/CD

Configuration sources: `.github/workflows/ci.yml`, `.github/workflows/documentation.yml` and `.github/workflows/publish-image.yml`.

| Workflow/job | Responsibility |
|---|---|
| Backend CI — `changes` | Detect affected Maven modules |
| `libs` | Verify, Spotless and SpotBugs for affected libraries |
| `service (<name>)` | Tests, coverage, observability checks, JAR and SBOM |
| `repo-checks` | Root Spotless check |
| `sonar`, `sonar-libs` | Conditional SonarQube analysis |
| `ci-result` | Aggregate pipeline results |
| Documentation | Validate documents, links, translations and Jekyll build; deploy Pages from `main` |
| Backend Container | Build images, conditionally publish to GHCR and update the DEV GitOps manifest |

Backend CI runs on PRs/pushes into `dev` and `main`, as well as manual dispatch. Sonar jobs run only under workflow-defined conditions (such as pushes to `main` or same-repository PRs into `main`). Skipped jobs for unchanged modules are expected. A successful commit or push **does not** mean CI passed; inspect GitHub Actions.

## Release

When `dev` is release-ready, maintainers open **`dev` → `main`**, review and verify CI. Immutable images use SHA tags (`ghcr.io/nitrogen-nit/nitrogen-backend/<service>:sha-<commit>`); version tags can also use `v*.*.*`.

**Publishing an image is not production deployment.** A release requires migrations, runtime secrets, rollout, health checks and post-deployment observation. Tag/manual builds alone do not establish that every quality gate was passed.

## Definition of Done

A contribution is complete when applicable tests pass; architecture boundaries remain valid; migrations/contracts are updated; bilingual docs match released behavior; review is complete; and reproducible verification steps are provided.

### Documentation checks

```bash
node --test documentation/scripts/check-docs.test.mjs
node documentation/scripts/check-docs.mjs
```

Leave a blank line before Markdown tables and check permalinks, navigation and Mermaid diagrams. Confirm the Documentation GitHub Actions workflow/Jekyll build. See [Writing documentation]({{ '/en/developer/guidelines/documentation.html' | relative_url }}).
