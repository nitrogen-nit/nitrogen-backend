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

The integration/messaging code lives in `libs/nitrogen-platform`, but each service keeps `outbox_events` and `processed_messages` in its own database. The publisher reads only the outbox of the running service. The `web` profile enables the publisher and the `worker` profile enables listeners; local Compose starts `web` for every service and a worker for the three services with a consumer: `authoring-worker`, `delivery-worker`, `notification-worker`. The consumer example below shows how to write a listener.

## Overview

```mermaid
sequenceDiagram
    participant S as Service
    participant D as PostgreSQL
    participant P as Publisher
    participant R as RabbitMQ
    participant C as Consumer
    S->>D: Save data + outbox
    P->>D: Claim committed event
    P->>R: Publish
    R-->>P: Confirm
    P->>D: PUBLISHED
    R->>C: Deliver event
    Note over C: Deduplicate and commit
    C-->>R: ACK
```

*Path of one event*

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

Each consumer queue is declared by the feature that owns the consumer. When several services consume an event, each consumer needs its own retry queue that dead-letters straight back to its queue (see `ReplicaTopologyConfig`): the shared retry queue republishes to the event exchange, so every service gets another copy each time one fails. An event that no queue is bound to is returned by the broker, and the publisher records it as a publish failure (see below).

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

| State | When | Next |
|---|---|---|
| `PENDING` | `OutboxApi.append` inside the business transaction; or a failed publish with retries left (`retry_count + 1`, `next_retry_at` backed off) | The publisher claims it (`locked_by`, `locked_until`) and publishes |
| `PUBLISHED` | Broker ack | Done |
| `FAILED` | Retries exhausted | Done; handled manually |

`OutboxApi.findFailed(limit)` returns `FAILED` rows for an operations screen.

## Outbox publisher

`OutboxPublisher` runs in the `web` profile (the scheduler is enabled only in `web`, see `SchedulingConfig`), every `publish-interval`. Spring AMQP enables `publisher-confirm-type: correlated`, `publisher-returns` and `template.mandatory`.

```mermaid
sequenceDiagram
    participant P as OutboxPublisher
    participant DB as outbox_events
    participant MQ as RabbitMQ
    P->>DB: Claim event
    P->>MQ: Publish event
    alt ack
        P->>DB: PUBLISHED
    else Publish failed
        P->>DB: Retry or mark FAILED
    end
```

- Publishing happens outside the transaction; only the worker holding the lease can update the row.
- Several replicas run safely in parallel thanks to `SKIP LOCKED` and the lease; when a replica dies, its lease expires and the row is claimed again.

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
    participant C as Consumer
    participant V as Validator
    participant DB as PostgreSQL
    MQ->>C: deliver(envelope)
    C->>V: validate envelope
    C->>DB: BEGIN
    C->>DB: INSERT processed_messages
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

Illustrative example:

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

The table has an `ix_processed_messages_processed_at` index for time-based cleanup; no job deletes old rows automatically.
