# 005 - Optimistic Locking and Idempotency

## Context
Adjuster writes may overlap, and browser retries or duplicate submissions must not repeat claim changes or events.

## Decision
Use JPA `@Version` and return quoted claim versions as ETags. For status and financial writes, insert the idempotency record inside the same transaction as the claim update and event. The unique `(adjuster_id, key, endpoint)` index prevents concurrent reuse; failed transactions roll back the record, while successful 2xx responses are replayable.

## Alternatives
- Last-write-wins: rejected because concurrent changes can overwrite adjuster work.
- Separate idempotency transactions: rejected because cleanup and status polling make failures harder to make atomic.

## Consequences
Stale edits return 412 and duplicate replay is safe. Caseload ETag generation additionally scans the full filtered set to fingerprint time, payment, event, and version changes; this makes freshness accurate but costs work proportional to the filtered set even for a small page.
