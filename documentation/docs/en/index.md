---
permalink: /en/
layout: default
title: "Nitrogen documentation"
last_reviewed: 2026-12-09
lang: en
ref: home
---

# Nitrogen documentation

Development and operations documentation for the current Maven multi-module layout of Nitrogen. The system consists of the learner, authoring, delivery and notification services. Every page also exists in Vietnamese; use the **Tiếng Việt** button at the top of the page to switch.

| Task | Start here |
|---|---|
| Understand the services and libraries | [System architecture]({{ '/en/developer/architecture/overview.html' | relative_url }}) |
| Set up Docker, run one service or debug in IntelliJ | [Local setup]({{ '/en/developer/setup.html' | relative_url }}) |
| Pick up a task, create a branch, commit and open a PR | [Development process]({{ '/en/developer/development-process.html' | relative_url }}) |
| Configure authentication and check endpoint permissions | [Authentication and authorization]({{ '/en/developer/security/authentication-and-authorization.html' | relative_url }}) |
| Run tests, read coverage and CI | [Testing and release]({{ '/en/developer/testing-and-release.html' | relative_url }}) |
| Find the data each service owns | [Service/module ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}) |
| Understand the API and data of a service | [Identity]({{ '/en/developer/services/identity.html' | relative_url }}), [Practice]({{ '/en/developer/services/practice.html' | relative_url }}) |
| Look up a term | [Glossary]({{ '/en/developer/glossary.html' | relative_url }}) |
| Learn why the architecture is the way it is | [Architecture decisions]({{ '/en/developer/decisions/index.html' | relative_url }}) |
| Configure and operate | [Environment and secrets]({{ '/en/admin/environment-and-secrets.html' | relative_url }}), [observability]({{ '/en/admin/observability.html' | relative_url }}) |
| Fix a problem | [Troubleshooting]({{ '/en/admin/troubleshooting.html' | relative_url }}) |

The list and status of ADRs is on [architecture decisions]({{ '/en/developer/decisions/index.html' | relative_url }}). The decision in force is [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }}). The monolith ADR has been retired; the module rules that still matter live in [ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}), [coding conventions]({{ '/en/developer/guidelines/coding-conventions.html' | relative_url }}) and ADR 0002–0003.
