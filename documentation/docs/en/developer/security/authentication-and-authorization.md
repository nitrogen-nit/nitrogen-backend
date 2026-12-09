---
layout: default
permalink: /en/developer/security/authentication-and-authorization.html
title: "Current authentication and authorization"
lang: en
ref: developer/security/authentication-and-authorization
---

# Current authentication and authorization

## Shared filter chain

`SecurityConfig` lives in `libs/nitrogen-platform/src/main/java/vn/nitrogen/platform/security/`. Every service is STATELESS, with HTTP Basic and form login disabled. The JWT resource server is enabled when Spring can create a `JwtDecoder`, usually through `issuer-uri` or `jwk-set-uri`.

Public GETs are the actuator health/info/prometheus endpoints; Swagger/OpenAPI is open. Public POSTs come from `nitrogen.security.public-post-endpoints`; only identity-service declares registration and email verification today. Every other request requires authentication.

CSRF stays enabled even when JWT is configured, except for the declared public POSTs. Business POSTs with a bearer token can therefore be rejected without a CSRF token; this documentation does not treat bearer writes as production-ready. Decide and test a CSRF policy per credential type before changing the code.

## Tokens and identity

`AuthenticatedUser.id(authentication)` reads `Authentication.getName()` and parses it as a UUID. With the default JWT configuration the name comes from `sub`. The current contract requires the issuer to put the Nitrogen user id (a UUID) in `sub`; there is no `AccountResolver` port or `(iss, sub)` mapping in the code anymore.

You cannot switch to an issuer with its own subjects by changing the URL and assuming that subject equals `users.id`. Using an external issuer requires an identity-linking design or a trusted `userId` claim, plus matching converter changes and tests.

## Resource server configuration

Example of running one service against a deployed issuer that meets the subject contract:

```bash
SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI=https://issuer.example.com \
  ./scripts/run-web-dev.sh practice-service
```

This is an example URL, not a server in Compose. The JWK Set can be configured through `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_JWK_SET_URI`. Setting only the JWKS URI does not make sure the issuer is validated; audience, scope, role and service-caller identity requirements must be configured and tested explicitly. Never accept an ID token as an access token.

## What exists and what is missing

Identity has `POST /api/v1/auth/registrations` and `POST /api/v1/auth/email-verifications`. Having refresh/reset/OAuth tables in the schema does not mean there is HTTP login, access token issuing, refresh or password reset. There is no Keycloak or Authorization Server in the repository.

Practice uses the caller for creating and listing attempts. However, `GET /api/v1/practice-attempts/{attemptId}` calls `findById(attemptId)` without an ownership check. This limitation must be fixed in code with its own tests; updating the documentation does not change the behavior.

Services do not ask Identity about account status on each request. A valid JWT does not prove the user is not locked right now; a TTL, revocation or a suitable projection/introspection still has to be decided. Global roles and resource permissions are incomplete; an `internal` prefix or a private network does not create authorization on its own.

See [Identity]({{ '/en/developer/services/identity.html' | relative_url }}), [REST conventions]({{ '/en/developer/guidelines/rest-api-conventions.html' | relative_url }}) and the [review checklist]({{ '/en/developer/guidelines/review-checklist.html' | relative_url }}).
