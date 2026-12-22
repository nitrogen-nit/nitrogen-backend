---
layout: default
permalink: /en/developer/testing-and-release.html
title: "Testing and release"
last_reviewed: 2026-12-21
lang: en
ref: developer/testing-and-release
---

# Testing and release

Commands run from the `nitrogen-backend` root.

## Tests and code quality

### Checks before committing

```bash
# Formatting and static analysis, matching the formatting and static-analysis steps in CI.
./mvnw -B --no-transfer-progress -DskipTests compile spotless:check spotbugs:check

# All tests, packaging and the JaCoCo thresholds; Docker must be running.
./mvnw -B --no-transfer-progress clean verify
```

`verify` runs JaCoCo but does not call `spotless:check`, `spotbugs:check` or `sonar:sonar` on its own; run those commands separately as above. `spotless:apply` rewrites file formatting, so review its result before committing.

Running one group quickly:

```bash
./mvnw test -Punit
./mvnw test -Parchitecture
./mvnw test -Pintegration
./mvnw test -Pmigration

# Skip tests tagged @Tag("docker") when Docker is not available.
./mvnw test -Pno-docker
```

Testcontainers starts its own containers for tests; the local Compose stack does not need to be running. A real PostgreSQL is used to test JSONB, partial indexes and constraints. Running one group or `no-docker` does not replace the full test run before merging; `verify -Pno-docker` still checks coverage and may fall below the thresholds because integration tests are skipped.

### Reports

| Report | Location after a successful run |
|---|---|
| Test results | `<module>/target/surefire-reports/` |
| JaCoCo HTML | `<module>/target/site/jacoco/index.html` |
| JaCoCo XML | `<module>/target/site/jacoco/jacoco.xml` |
| Dependency SBOM | `services/<service>/target/bom.json` |

`<module>` is `libs/<lib>` or `services/<service>`. JaCoCo thresholds in the root `pom.xml`: **line coverage ≥ 80%**, **branch coverage ≥ 70%**, applied to each Maven module after the configured exclusions (`nitrogen-test-support` is not measured, and is also excluded from Sonar coverage because it is test infrastructure). SonarQube has its own Quality Gate, which is not the same as the local JaCoCo check.

On macOS, open a report with:

```bash
open services/delivery/target/site/jacoco/index.html
```

### SonarQube Cloud

CI reads `SONAR_HOST_URL` and `SONAR_ORGANIZATION` from GitHub Actions Variables and `SONAR_TOKEN` from Actions Secrets. **Project keys are configured per service** with `SONAR_PROJECT_KEY_LEARNER`, `SONAR_PROJECT_KEY_AUTHORING`, `SONAR_PROJECT_KEY_DELIVERY`, `SONAR_PROJECT_KEY_NOTIFICATION`, while `sonar-libs` uses `SONAR_PROJECT_KEY_LIBS`. Do not assume the root `pom.xml` project key is shared by the CI jobs.

To run it manually, provide `SONAR_TOKEN` through a safe environment; never put the token directly in the command history or in a committed file:

```bash
./mvnw -B --no-transfer-progress verify sonar:sonar \
  -Dsonar.host.url=https://sonarcloud.io \
  -Dsonar.organization=nitrogen-nit
```

Analyze only branches your plan supports. According to the [SonarQube Cloud subscription documentation](https://docs.sonarsource.com/sonarqube-cloud/administering-sonarcloud/managing-subscription/subscription-plans), the Free plan supports branch analysis for the main branch and PR analysis when the target is the main branch. A public repository does not by itself prove that the organization is on the OSS plan.

If you see `Organization is not allowed to access data from non main branches`, the report may have uploaded successfully but the organization cannot read results for that branch. Check the plan and the main branch in Sonar; do not work around it by renaming the branch to `main` or by treating a skipped Quality Gate wait as a pass.

With the `feature → dev → main` workflow, **Backend CI** (`.github/workflows/ci.yml`) uses `changes` to detect affected modules. The `libs` and matrix `service` jobs perform tests, formatting, static analysis, Maven `verify`/JaCoCo checks and artifact packaging as applicable. The actual Sonar jobs are **`sonar`** (service matrix) and **`sonar-libs`** (libraries); they run conditionally on pushes to `main`, same-repository PRs targeting `main`, and manual dispatch on `main` after the relevant build job succeeds. PRs targeting `dev` do not trigger these Sonar jobs. See [development process]({{ '/en/developer/development-process.html' | relative_url }}) for the job list and container workflow.

## Development and release process

Branches, commits, pull requests, the CI job list, the `dev → main` release and the Definition of Done are described in the [development process]({{ '/en/developer/development-process.html' | relative_url }}).
