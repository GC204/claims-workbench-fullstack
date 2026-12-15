# 005 - Optimistic Locking and Idempotency

## Context
Claim and payment writes can overlap, and retries must not duplicate financial or status changes.

## Decision
Insert `IDEMPOTENCY_RECORD` with the request hash and response_status 200 at the start of each status write's single `@Transactional` business transaction. Use the unique `(adjuster_id, key, endpoint)` index as the mutex: the first transaction owns the key and the loser waits on the insert, then re-reads once for a committed record and replays it or returns 422 for a different body. If no committed record exists, rethrow as 409. Because the record, claim change, and claim event share the transaction, failures roll back everything and keys remain reusable; only 2xx responses are persisted.

## Alternatives considered
Last-write-wins was considered, but it risks overwriting concurrent adjuster changes. Server-side locking was considered, but it holds database sessions longer and complicates retries.

## Consequences
Concurrent changes are detected and duplicate writes become safe. Clients must refresh and resend with an updated ETag, and idempotency records require retention and cleanup.

Caseload fingerprinting scans the filtered set, so ETag generation costs work proportional to that set even when the requested page is small. The fingerprint and page are read within one repeatable-read transaction so they represent the same database snapshot.
