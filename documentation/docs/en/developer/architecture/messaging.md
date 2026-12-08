---
layout: default
permalink: /en/developer/architecture/messaging.html
title: "Messaging, outbox and idempotent consumer"
lang: en
ref: developer/architecture/messaging
---

# Messaging, outbox and idempotent consumer

This page follows an event from the business transaction to the consumer: RabbitMQ topology, transactional outbox, outbox publisher and idempotent consumer. The underlying decision is [ADR 0003]({{ '/en/developer/decisions/0003-transaction-and-outbox-boundaries.html' | relative_url }}).

## Service boundary

The integration/messaging code lives in `libs/nitrogen-platform`, but each service keeps `outbox_events` and `processed_messages` in its own database. The publisher reads only the outbox of the running service. The `web` profile enables the publisher and the `worker` profile enables listeners; local Compose starts only `web`, so no consumer worker runs on its own. There is no production `RabbitListener` under `services/` yet; the consumer example below shows how to implement one, not a running listener.

## Overview

```mermaid
flowchart LR
    subgraph TX[Business transaction]
        S[Module service] --> D[(Module tables)]
        S --> O[(integration.outbox_events<br/>PENDING)]
    end
    O --> P[OutboxPublisher<br/>web profile]
    P -->|publisher confirm| X[["nitrogen.events.v1<br/>topic exchange"]]
    X --> Q[Consumer queue]
    Q --> C[RabbitIdempotentConsumer<br/>worker profile]
    C --> PM[(integration.processed_messages)]
```

- A module writes its data and the outbox row in **the same transaction** through `OutboxApi.append` (`Propagation.MANDATORY`: calling it outside a transaction is an error).
- No module calls RabbitMQ directly from inside a transaction.
- Consumers avoid double processing with `integration.processed_messages`; a message can arrive more than once (at-least-once). Dedup protects database changes in the same transaction; external side effects such as SMTP need their own idempotency or reconciliation.

## RabbitMQ topology

Declared centrally in `RabbitTopologyConfig`; the names live in `MessagingTopology`.

| Component | Name | Notes |
|---|---|---|
| Event exchange | `nitrogen.events.v1` | Topic, durable. The publisher sends every event here with the outbox row's `routing_key`. |
| Retry exchange | `nitrogen.retry.v1` | Topic, durable. |
| Retry queue | `nitrogen.retry.30s.v1` | Quorum, 30 second TTL, dead-letters back to `nitrogen.events.v1`. Bound to `#`. |
| Dead-letter exchange | `nitrogen.dead-letter.v1` | Topic, durable. |
| Dead-letter queue | `nitrogen.events.dlq.v1` | Quorum. Bound to `#`. |

Each consumer queue is declared by the feature that owns the consumer. An event that no queue is bound to is returned by the broker, and the publisher records it as a publish failure (see below).

## Message envelope

Every message uses `MessageEnvelope` (§17.3), serialized as JSON:

| Field | Meaning |
|---|---|
| `messageId` | Outbox row id; the consumer's dedup key |
| `messageType` | The outbox row's `event_type`, for example `identity.UserRegistered` |
| `schemaVersion` | Payload version; consumers must check it explicitly |
| `correlationId` | Links messages of one business flow |
| `causationId` | The `messageId` that caused this message (may be null) |
| `aggregateType`, `aggregateId` | Source aggregate |
| `occurredAt` | When the event happened, not when it was published |
| `payload` | JSON object, validated against `contracts/json-schema/messages/` |

The envelope is a contract across versions: during a rolling deploy, a message sent by the new version can reach an old worker. Never change the meaning of a released `schemaVersion` (§13.3).

## Transactional outbox

Table `integration.outbox_events`; the life cycle of a row:

```mermaid
stateDiagram-v2
    [*] --> PENDING: OutboxApi.append (inside the business transaction)
    PENDING --> PENDING: claim (locked_by, locked_until)
    PENDING --> PUBLISHED: broker ack
    PENDING --> PENDING: error, retry_count + 1, next_retry_at backed off
    PENDING --> FAILED: retries exhausted
    PUBLISHED --> [*]
    FAILED --> [*]
```

`OutboxApi.findFailed(limit)` returns `FAILED` rows for an operations screen.

## Outbox publisher

`OutboxPublisher` runs in the `web` profile (the scheduler is enabled only in `web`, see `SchedulingConfig`), every `publish-interval`. Spring AMQP enables `publisher-confirm-type: correlated`, `publisher-returns` and `template.mandatory`.

1. **Claim:** `claimPending` selects up to `batch-size` rows with `status = 'PENDING'`, `next_retry_at <= now` and no active hold (`locked_until` null or expired), ordered by `occurred_at`, using `FOR UPDATE SKIP LOCKED`; it writes `locked_by = worker id`, `locked_until = now + lease-duration`, then **commits**.
2. **Publish outside the transaction:** send the envelope to `nitrogen.events.v1` with publisher confirm and mandatory return, waiting up to `confirm-timeout`.
3. **Record the outcome:** only the worker that holds the lease can update the row:
   - ack and not returned → `PUBLISHED`;
   - nack, returned, timeout or exception → increment `retry_count`, push `next_retry_at` back with exponential backoff; after `max-retries` → `FAILED`.

Several replicas can run in parallel safely: `SKIP LOCKED` and the lease stop two workers from claiming the same row; if a replica dies midway, its lease expires and another worker claims the row again.

Error codes written to `last_error_code`:

| Code | When |
|---|---|
| `RABBIT_CONFIRM_NACK` | Broker nack |
| `RABBIT_MESSAGE_RETURNED` | No queue accepts the routing key |
| `RABBIT_CONFIRM_TIMEOUT` | No confirm within `confirm-timeout` |
| `RABBIT_PUBLISH_ERROR` | Exception while sending |
| `RABBIT_PUBLISH_INTERRUPTED` | Thread interrupted |

### Configuration

| Property | Environment variable | Default |
|---|---|---|
| `nitrogen.outbox.publish-interval` | `NITROGEN_OUTBOX_PUBLISH_INTERVAL` | `PT5S` |
| `nitrogen.outbox.batch-size` | `NITROGEN_OUTBOX_BATCH_SIZE` | `100` |
| `nitrogen.outbox.lease-duration` | `NITROGEN_OUTBOX_LEASE_DURATION` | `PT30S` |
| `nitrogen.outbox.confirm-timeout` | `NITROGEN_OUTBOX_CONFIRM_TIMEOUT` | `PT10S` |
| `nitrogen.outbox.max-retries` | `NITROGEN_OUTBOX_MAX_RETRIES` | `8` |
| `nitrogen.outbox.retry-base-delay` | `NITROGEN_OUTBOX_RETRY_BASE_DELAY` | `PT5S` |
| `nitrogen.outbox.retry-max-delay` | `NITROGEN_OUTBOX_RETRY_MAX_DELAY` | `PT15M` |
| `nitrogen.outbox.worker-id` | — | `${HOSTNAME}-<uuid>` |

Backoff: retry *n* waits `retry-base-delay × 2^(n-1)`, capped at `retry-max-delay` (by default 5s, 10s, 20s, … up to 15 minutes).

## Idempotent consumer

Module consumers use `RabbitIdempotentConsumer` with manual acknowledgement:

```mermaid
sequenceDiagram
    participant MQ as RabbitMQ
    participant C as RabbitIdempotentConsumer
    participant V as MessageEnvelopeValidator
    participant DB as PostgreSQL
    MQ->>C: deliver(envelope)
    C->>V: validate envelope
    C->>DB: BEGIN
    C->>DB: INSERT processed_messages (consumer_name, message_id) ON CONFLICT DO NOTHING
    alt new row
        C->>DB: business side effect (handler)
        C->>DB: COMMIT → PROCESSED
    else already present
        C->>DB: COMMIT → DUPLICATE (handler does not run)
    end
    C->>MQ: basicAck
```

- The dedup marker and the side effect commit **together**: if the handler fails, both roll back, the message is not acked and will be redelivered.
- The dedup key is `(consumer_name, message_id)`, so different consumers receiving the same message process it independently.
- An envelope missing a required field throws `InvalidMessageEnvelopeException` before touching the database.

Illustrative example; there is no business consumer in the codebase yet:

```java
@RabbitListener(queues = "progress.user-registered.v1", ackMode = "MANUAL")
void onUserRegistered(MessageEnvelope envelope, Channel channel,
                      @Header(AmqpHeaders.DELIVERY_TAG) long tag) throws Exception {
    rabbitIdempotentConsumer.processAndAcknowledge(
            "progress.user-registered", envelope, channel, tag,
            message -> progressService.initialize(message.aggregateId()));
}
```

`@RabbitListener` registers only in the `worker` profile. Listener configuration is in the `worker` document of `nitrogen-defaults.yml` (`nitrogen-platform` library):

| Property | Environment variable | Default |
|---|---|---|
| `spring.rabbitmq.listener.simple.acknowledge-mode` | — | `manual` |
| `spring.rabbitmq.listener.simple.prefetch` | `NITROGEN_RABBIT_PREFETCH` | `10` |
| `spring.rabbitmq.listener.simple.concurrency` | `NITROGEN_RABBIT_CONCURRENCY` | `2` |
| `spring.rabbitmq.listener.simple.max-concurrency` | `NITROGEN_RABBIT_MAX_CONCURRENCY` | `8` |
| `spring.rabbitmq.listener.simple.default-requeue-rejected` | — | `false` (rejected messages do not loop forever) |

## Cleaning up `processed_messages`

The table has an `ix_processed_messages_processed_at` index for time-based cleanup; the cleanup job is not implemented yet.
