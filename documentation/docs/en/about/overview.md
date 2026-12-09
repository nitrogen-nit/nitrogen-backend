---
layout: default
permalink: /en/about/overview.html
title: "Nitrogen overview"
lang: en
ref: about/overview
---

# Nitrogen overview

Nitrogen is a learning and exam-preparation platform for Vietnamese high school chemistry (THPT). The server code is split into identity-service, authoring-service, practice-service and learning-service in one Maven multi-module repository.

## Scope

Identity manages accounts and audit/security events. Authoring holds the content, question bank and exam definition modules. Practice manages practice attempts and grading data. Learning holds progress and flashcards.

These business areas do not mean every feature is finished. Identity has registration and email verification but does not issue access tokens yet; Authoring and Learning have schema only, no business code yet. The detailed status is on the [documentation home]({{ '/en/' | relative_url }}) and in the [system architecture]({{ '/en/developer/architecture/overview.html' | relative_url }}).

## Reading by role

Developers start with [setup]({{ '/en/developer/setup.html' | relative_url }}), then architecture, security, conventions and testing. Administrators read configuration and secrets, observability and troubleshooting. Guides for students and teachers will be added when the matching product flows exist; no empty pages are created just to mirror the Artemis structure.
