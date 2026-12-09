---
layout: default
permalink: /en/about/overview.html
title: "Nitrogen overview"
lang: en
ref: about/overview
---

# Nitrogen overview

Nitrogen is a learning and exam-preparation platform for Vietnamese high school chemistry (THPT). The server code is split into the learner, authoring, delivery and notification services in one Maven multi-module repository; Keycloak is planned but not in the repository yet.

## Scope

learner manages accounts/profiles, audit/security events, learning progress and flashcards. authoring holds the curriculum, chemistry data, content, question bank and exam definition modules. delivery manages practice attempts and grading data. notification sends email in response to events from other services.

These business areas do not mean every feature is finished. The identity module in learner has registration and email verification but nothing issues access tokens yet; authoring and the progress/flashcard modules of learner have schema only, no business code yet. The detailed status is on the [documentation home]({{ '/en/' | relative_url }}) and in the [system architecture]({{ '/en/developer/architecture/overview.html' | relative_url }}).

## Reading by role

Developers start with [setup]({{ '/en/developer/setup.html' | relative_url }}), then architecture, security, conventions and testing. Administrators read configuration and secrets, observability and troubleshooting. Guides for students and teachers will be added when the matching product flows exist; no empty pages are created just to mirror the Artemis structure.
