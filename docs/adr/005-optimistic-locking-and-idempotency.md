# 005 - Optimistic Locking and Idempotency

## Context
Claim and payment writes can overlap, and retries must not duplicate financial or status changes.

## Decision
Use `If-Match` with the claim's strong quoted ETag and integer `version`; stale writes return 412. Use `Idempotency-Key` for status, reserve, payment, and message writes. Store only completed responses for replay. Replay with the same key and the same request body returns the original stored response; the same key with a different body returns 422. A concurrent in-flight request with the same key returns 409. Persist replay metadata in `IDEMPOTENCY_RECORD`, unique by `adjuster_id`, `key`, and `endpoint`. Every reserve, payment, or status write bumps `Claim.version`.

## Alternatives considered
Last-write-wins was considered, but it risks overwriting concurrent adjuster changes. Server-side locking was considered, but it holds database sessions longer and complicates retries.

## Consequences
Concurrent changes are detected and duplicate writes become safe. Clients must refresh and resend with an updated ETag, and idempotency records require retention and cleanup.
