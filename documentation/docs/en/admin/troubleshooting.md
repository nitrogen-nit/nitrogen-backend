---
layout: default
permalink: /en/admin/troubleshooting.html
title: "Troubleshooting"
lang: en
ref: admin/troubleshooting
---

# Troubleshooting

Check which service, profile and database you are using before fixing anything. Do not reset volumes that hold data you need.

## Common symptoms

| Symptom | Check / fix |
|---|---|
| `zsh: command not found: docker` on macOS | Open Docker Desktop; if the CLI is not on PATH, run `export PATH="/Applications/Docker.app/Contents/Resources/bin:$PATH"` in the current terminal, then check `docker version`. The local scripts also look for the CLI in this location. |
| Cannot connect to the Docker daemon | Start Docker Desktop/Engine, then check `docker info` and `docker context show`. |
| PostgreSQL `Connection refused` | Check that the `postgres` container is healthy, port `5432` and the JDBC URL. A backend on the host uses `localhost`; a backend in Compose uses `postgres`. |
| Password changed in `.env.local` but the database still rejects it | An initialised PostgreSQL volume keeps the old credentials. Change the password inside the database or use the right credentials; changing the bootstrap variables does not change the password in an existing volume. |
| RabbitMQ `AmqpConnectException` | Check the container, AMQP port `5672`, hostname and credentials. Port `15672` is the management UI, not AMQP. |
| Port `8081`–`8084` already in use | Stop that service's container before running from IntelliJ, or set another port with `NITROGEN_WEB_PORT`. |
| `/` or `/health` returns `401` | Use `/actuator/health/readiness` or Swagger; see the authentication notes. |
| Flyway checksum mismatch | Compare the migration with the version that ran, restore the original file and add a new migration. Never `repair` the history of a shared database on your own. |
| Hibernate schema validation fails | Check that you use the right database/profile and that the new migration ran; do not switch to `ddl-auto=update` to hide the error. |
| Testcontainers cannot find Docker | Check the Docker daemon and context in the same terminal/IDE environment that runs the tests. |
| JaCoCo fails after running only some tests | Run `clean verify` with all tests; read the report and add tests for the missing branches. |
| Sonar rejects data outside main, or PR results into `dev` cannot be viewed | Expected on the Free plan; `backend-sonar` runs only for PRs into `main` and pushes to `main`, while `backend-coverage` checks coverage. See the section below. |
| Sonar reports `HTTP 403` when fetching JRE metadata | `SONAR_TOKEN` expired or was revoked. Create a new token in SonarQube Cloud → **My Account → Access tokens**, then update the repository secret `SONAR_TOKEN`. |

## Sonar limits on the Free plan

The SonarQube Cloud Free plan analyzes only the main branch and PRs that target it. CI handles this with two jobs in `.github/workflows/ci.yml`:

| Job | Runs on | Checks |
|---|---|---|
| `backend-coverage` | Every PR/push Backend CI runs on | `./mvnw verify`: all tests and the JaCoCo thresholds |
| `backend-sonar` | PRs into `main` from this repository, pushes to `main`, manual runs on `main` | Sonar analysis and Quality Gate |

Condition of `backend-sonar`:

```yaml
if: >-
  (github.event_name == 'push' && github.ref == 'refs/heads/main') ||
  (github.event_name == 'pull_request' && github.base_ref == 'main' &&
   github.event.pull_request.head.repo.full_name == github.repository) ||
  (github.event_name == 'workflow_dispatch' && github.ref == 'refs/heads/main')
```

In the branch rules, make `backend-coverage` a required check for both `dev` and `main`; make `backend-sonar` required only for `main`. If `dev` still requires `backend-sonar`, PRs into `dev` wait for a check that never runs.

