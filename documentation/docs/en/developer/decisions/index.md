---
layout: default
permalink: /en/developer/decisions/index.html
title: "Architecture decisions (ADR)"
last_reviewed: 2026-12-09
lang: en
ref: developer/decisions/index
---

# Architecture decisions (ADR)

An ADR (Architecture Decision Record) captures one architectural decision: the context at the time, the option chosen and its consequences. The code shows what the system does; the ADR explains why it was built that way and under which conditions the choice must be revisited.

## Index

| ADR | Decision | Status |
|---|---|---|
| 0001 | Modular monolith boundaries | Retired. The system is no longer one application; the module rules that still matter live in [module ownership]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}). The old text is in Git history (`docs/adr/0001-modular-monolith-boundaries.md`). |
| [0002]({{ '/en/developer/decisions/0002-cross-module-references.html' | relative_url }}) | Reference other modules by UUID, not by JPA association | Accepted |
| [0003]({{ '/en/developer/decisions/0003-transaction-and-outbox-boundaries.html' | relative_url }}) | No external calls inside a transaction; events go through the outbox | Accepted |
| [0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }}) | Split into services: learner, authoring, delivery, notification | Accepted |
| [0005]({{ '/en/developer/decisions/0005-identity-authentication-and-revocation.html' | relative_url }}) | Identity authentication and revocation | Accepted |

ADR numbers are never reused, even after an ADR is retired.

## When an ADR is needed

Write an ADR when a change is hard to reverse or affects many modules:

- adding, merging or splitting services, or moving a module to another service;
- changing how services communicate (HTTP, events, broker);
- changing authentication, authorization or where personal data is stored;
- adding an infrastructure component (database, cache, broker, identity provider);
- relaxing a rule from an existing ADR.

Small library choices, naming or refactoring within one module do not need an ADR; explain them in the PR description.

## Process

1. Create `documentation/docs/vi/developer/decisions/NNNN-short-name.md` and its English version `documentation/docs/en/developer/decisions/NNNN-short-name.md` with the next number and status **Proposed**.
2. Add both pages to `documentation/_data/sidebar_developer.yml` and `sidebar_developer_en.yml`, and to the table above in both languages.
3. Open a dedicated PR for the ADR, or include it in the first PR that applies the decision.
4. On merge, set the status to **Accepted**. When a later decision replaces it, set **Superseded by NNNN** and keep the file; retire it only when it has no reference value left.

## Template

```markdown
---
layout: default
permalink: /en/developer/decisions/NNNN-short-name.html
title: "NNNN Decision title"
lang: en
ref: developer/decisions/NNNN-short-name
---

# NNNN Decision title

## Status

Proposed | Accepted | Superseded by NNNN

## Context

The problem, constraints and figures at the time of the decision.

## Decision

The option chosen, written as rules that can be checked.

## Consequences

What we gain, what we give up, follow-up work and the conditions for revisiting the decision.
```
