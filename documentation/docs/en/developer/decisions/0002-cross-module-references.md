---
permalink: /en/developer/decisions/0002-cross-module-references.html
layout: default
title: "0002 Cross-module references"
lang: en
ref: developer/decisions/0002-cross-module-references
---

# 0002 Cross-module references

## Status

Accepted.

## Context

Nitrogen schemas can use foreign keys for database integrity. JPA object
associations across modules are different: they let Hibernate lazy-load,
cascade and dirty-check through another module's aggregate.

That behavior merges persistence boundaries that should remain explicit.

## Decision

Cross-module references in Java use IDs, not object associations.

- Store the referenced ID as `UUID`.
- Mark explicit cross-module database references with `@ModuleReference("<module>")`.
- Call the referenced module through its `api` facade only within the same service. Across services use HTTP/event contracts or a local projection.
- Do not map JPA associations to another module with `@ManyToOne`, `@OneToOne`, `@OneToMany`, `@ManyToMany` or `@ElementCollection`.
- Do not keep direct entity/domain fields from another module.

Database foreign keys across schemas remain allowed when they protect data
integrity and are reviewed.

Since [ADR 0004]({{ '/en/developer/decisions/0004-microservice-split.html' | relative_url }}) this applies only between modules
of the same service. Schemas of different services live in different databases,
so a foreign key between them is impossible; the former
`practice.practice_attempts.user_id → identity.users(id)` key was removed.

## Consequences

The database can stay consistent without merging module aggregates in Java.
Services must perform explicit lookups through module APIs instead of relying on
lazy-loading.

Ambiguous fields cannot be inferred safely from names alone. The
`@ModuleReference` marker makes UUID-only enforcement precise for future entity
code.

## Alternatives considered

- JPA associations across modules: convenient, but it makes transaction and loading boundaries unclear.
- Plain ID fields without annotation: low ceremony, but tooling cannot reliably know which IDs cross module boundaries.
- No database foreign keys across schemas: simpler ownership, but weaker integrity for important relations within a single service database.

## Enforcement

- `AbstractModuleEntityTest` blocks cross-module JPA/domain references.
- `@ModuleReference` fields must be `UUID`, target an existing module and not point back to the owning module.
- `FlywayMigrationOwnershipTest` requires cross-schema references to be explicitly approved.
- `ArchitectureRuleFixtureTest` includes negative fixtures for cross-module entity associations and non-UUID references.
