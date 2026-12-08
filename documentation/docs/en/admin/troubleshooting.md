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
| Sonar rejects data outside main | Limit the Sonar job to what your plan supports; keep an independent `verify` job so coverage is still checked on `dev`. |

## Sonar limits on the Free plan

To adapt CI to Sonar Free, add a condition at the `backend-sonar` job level (assuming the main branch on Sonar is `main`):

```yaml
if: >-
  (github.event_name == 'push' && github.ref == 'refs/heads/main') ||
  (github.event_name == 'pull_request' && github.base_ref == 'main' &&
   github.event.pull_request.head.repo.full_name == github.repository) ||
  (github.event_name == 'workflow_dispatch' && github.ref == 'refs/heads/main')
```

At the same time, move `./mvnw clean verify` into a coverage job that runs for every PR/push CI supports, and make the build/release steps depend on it. Today `verify` is called only inside the Sonar job; if you just skip Sonar on `dev`, CI also stops checking the JaCoCo thresholds on that branch. Check the required checks in the branch rules so that a Sonar check that is never created for PRs into `dev` is not required.
