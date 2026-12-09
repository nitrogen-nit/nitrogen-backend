---
layout: default
permalink: /en/about/overview.html
title: "Nitrogen overview"
lang: en
ref: about/overview
---

# Nitrogen overview

Nitrogen is a learning and exam-preparation platform for Vietnamese high school chemistry (THPT). The server code is split into the core, content and learning-runtime services (names from plan v3) in one Maven multi-module repository; a notification service and Keycloak are planned but not in the repository yet.

## Scope

core manages accounts/profiles, audit/security events, learning progress and flashcards. content holds the curriculum, chemistry data, content, question bank and exam definition modules. learning-runtime manages practice attempts and grading data.

These business areas do not mean every feature is finished. The identity module in core has registration and email verification but nothing issues access tokens yet; content and the progress/flashcard modules of core have schema only, no business code yet. The detailed status is on the [documentation home]({{ '/en/' | relative_url }}) and in the [system architecture]({{ '/en/developer/architecture/overview.html' | relative_url }}).

## Reading by role

Developers start with [setup]({{ '/en/developer/setup.html' | relative_url }}), then architecture, security, conventions and testing. Administrators read configuration and secrets, observability and troubleshooting. Guides for students and teachers will be added when the matching product flows exist; no empty pages are created just to mirror the Artemis structure.
