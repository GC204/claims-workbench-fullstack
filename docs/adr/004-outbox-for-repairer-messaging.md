# 004 - Outbox for Repairer Messaging

**Status:** PROPOSED, NOT IMPLEMENTED

## Context
Repairer delivery may be slow or unavailable. Accepted messages should be durable and retryable rather than lost after an HTTP call.

## Decision
When implemented, create the repairer message and `OUTBOX_MESSAGE` in one transaction, queue delivery, and retry `FAILED` messages. A worker should use `FOR UPDATE SKIP LOCKED` and at-least-once delivery semantics.

## Alternatives
- Synchronous delivery: simpler, but couples claims operations to partner availability.
- External broker: stronger infrastructure, but disproportionate for this assessment.

## Consequences
This ADR describes intended behavior only. No outbox table publisher or repairer delivery endpoints are implemented beyond domain/schema contract design.
