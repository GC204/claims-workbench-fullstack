# 004 - Outbox for Repairer Messaging

## Context
Repairer messages are asynchronous and must not be lost when the external delivery mechanism is slow or unavailable.

## Decision
Use `POST /api/v1/claims/{id}/messages` to create a repairer message and `OUTBOX_MESSAGE` record in the same database transaction. Creation sets `REPAIRER_MESSAGE.status = QUEUED`; workers move it to `SENT` or `FAILED`. Delivery is at-least-once: send the message `id` to the repairer as a deduplication key. Failures use exponential backoff via `next_attempt_at`, increment `attempt_count`, and update `failure_reason` and `last_error`; after a maximum attempt count, the status remains or becomes `FAILED`. Workers claim rows with `FOR UPDATE SKIP LOCKED`. `POST /api/v1/messages/{id}/retry` resets a `FAILED` message to `QUEUED`; retrying a non-FAILED message returns 409.

## Alternatives considered
A synchronous repairer call was considered for simplicity, and Kafka/RabbitMQ was considered for higher throughput. Both are more operationally complex for this application.

## Consequences
Accepted messages are durable and retryable, but delivery is at-least-once and consumers must remain idempotent. A broker solution could scale further but introduces infrastructure and another failure boundary.
