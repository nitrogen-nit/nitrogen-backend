---
layout: default
permalink: /en/about/overview.html
title: "Nitrogen overview"
last_reviewed: 2026-12-25
lang: en
ref: about/overview
---

# Nitrogen overview

Nitrogen is a learning and exam-preparation platform for Vietnamese high school chemistry (THPT). The server code is split into the learner, authoring, delivery and notification services in one Maven multi-module repository; Keycloak handles sign-in and issues access tokens.

## Scope

- Learner creates profiles from Keycloak accounts and stores audit and security events.
- Authoring stores curricula and validates the grade, chapter, lesson and topic hierarchy.
- Delivery lets learners create and read their own practice attempts.
- Notification consumes account events to maintain its local replica. Email delivery from backend events is still unimplemented.

The [module ownership guide]({{ '/en/developer/architecture/module-ownership.html' | relative_url }}) lists the schemas and tables in each service.

## Reading by role

Developers start with [setup]({{ '/en/developer/setup.html' | relative_url }}), then architecture, security, conventions and testing. Administrators read configuration and secrets, observability and troubleshooting. Guides for students and teachers will be added when the matching product flows exist; no empty pages are created just to mirror the Artemis structure.
