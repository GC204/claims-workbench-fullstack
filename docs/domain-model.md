# Domain Model

## Core Entities

```mermaid
erDiagram
    ADJUSTER ||--o{ CLAIM : assigned_to
    CLAIMANT ||--o{ CLAIM : submits
    POLICY ||--o{ CLAIM : covers
    CLAIM ||--o{ PAYMENT : has
    CLAIM ||--o{ CLAIM_EVENT : produces
    CLAIM ||--o{ DOCUMENT : contains
    CLAIM ||--o{ REPAIRER_MESSAGE : receives
    CLAIM ||--o{ OUTBOX_MESSAGE : publishes
    ADJUSTER ||--o{ IDEMPOTENCY_RECORD : creates

    ADJUSTER {
        uuid id PK
        string name
    }

    CLAIMANT {
        uuid id PK
        string name
        string contact
    }

    POLICY {
        uuid id PK
        decimal coverage_limit
        decimal deductible
        string currency
        date effective_from
        date effective_to
    }

    CLAIM {
        uuid id PK
        enum type "MOTOR|PROPERTY"
        string market
        enum status "NEW|UNDER_REVIEW|AWAITING_REPAIRER|APPROVED|SETTLED|REJECTED|CLOSED|REOPENED"
        date loss_date
        datetime reported_date
        uuid assigned_adjuster FK
        decimal reserve_amount
        string currency
        int version
        uuid claimant_id FK
        uuid policy_id FK
    }

    PAYMENT {
        uuid id PK
        uuid claim_id FK
        decimal amount
        enum status "PENDING|PAID|CANCELLED"
        string currency
        datetime created_at
        datetime paid_at
    }

    CLAIM_EVENT {
        uuid id PK
        uuid claim_id FK
        string event_type
        json payload
        datetime occurred_at
        uuid actor_adjuster_id FK
    }

    DOCUMENT {
        uuid id PK
        uuid claim_id FK
        string name
        string content_type
        bigint size_bytes
        datetime uploaded_at
        uuid uploaded_by_adjuster_id FK
    }

    REPAIRER_MESSAGE {
        uuid id PK
        uuid claim_id FK
        string recipient
        string body
        enum status "QUEUED|SENT|FAILED"
        datetime created_at
        datetime sent_at
        string failure_reason
        int attempt_count
    }

    OUTBOX_MESSAGE {
        uuid id PK
        string aggregate_type
        uuid aggregate_id
        string event_type
        json payload
        enum status "QUEUED|SENT|FAILED"
        datetime created_at
        datetime published_at
        datetime next_attempt_at
        string last_error
        int attempt_count
    }

    IDEMPOTENCY_RECORD {
        uuid id PK
        uuid adjuster_id FK
        string key
        string endpoint
        string request_hash
        integer response_status
        json response_body
        datetime created_at
    }
```

All monetary fields carry an ISO-4217 currency. Rollups are calculated only across records with the same `currency`.

Money is serialized by the API as a decimal string, for example `"1250.50"`. Clients must
not parse it to a floating-point number. The backend stores and calculates monetary values
as `BigDecimal` and uses ISO-4217 currency metadata to prevent cross-currency rollups.

`IDEMPOTENCY_RECORD` is unique on `(adjuster_id, key, endpoint)`.

## Claim Status State Machine

```mermaid
stateDiagram-v2
    [*] --> NEW
    NEW --> UNDER_REVIEW
    NEW --> REJECTED
    UNDER_REVIEW --> AWAITING_REPAIRER
    UNDER_REVIEW --> APPROVED
    UNDER_REVIEW --> REJECTED
    AWAITING_REPAIRER --> UNDER_REVIEW
    AWAITING_REPAIRER --> APPROVED
    APPROVED --> SETTLED
    SETTLED --> CLOSED
    REJECTED --> REOPENED
    CLOSED --> REOPENED
    REOPENED --> UNDER_REVIEW
```

## Allowed Transitions

| From status | Allowed next statuses |
|---|---|
| `NEW` | `UNDER_REVIEW`, `REJECTED` |
| `UNDER_REVIEW` | `AWAITING_REPAIRER`, `APPROVED`, `REJECTED` |
| `AWAITING_REPAIRER` | `UNDER_REVIEW`, `APPROVED` |
| `APPROVED` | `SETTLED` |
| `SETTLED` | `CLOSED` |
| `REJECTED` | `REOPENED` |
| `CLOSED` | `REOPENED` |
| `REOPENED` | `UNDER_REVIEW` |

No transition not listed in this table is permitted.

## Financial Exposure

The exposure calculations are all per-currency:

```text
paid = sum(amount of PAID payments)

outstanding_reserve = max(reserve_amount - paid, 0)

committed = sum(amount of PENDING payments)

policy_headroom = coverage_limit - (paid + outstanding_reserve)

breach = policy_headroom < 0
```

Definitions and invariants:

- `paid` includes only `PAID` payments.
- `outstanding_reserve` is the reserve remaining after paid payments.
- `committed` includes only `PENDING` payments.
- `committed` is a subset of the outstanding exposure and is **not** additive to `outstanding_reserve`.
- `policy_headroom` is `coverage_limit - paid - outstanding_reserve`.
- `breach` is true exactly when `policy_headroom < 0`.
- `CANCELLED` payments contribute to no total.
- Never sum monetary values across currencies. Payment, reserve, and policy currency mismatches must be rejected or excluded from rollups by a domain validation rule.
- `policy_headroom` equals `coverage_limit - reserve_amount` under these invariants; `max(reserve_amount - paid, 0)` is defensive.
- `coverage_limit` is a per-claim limit. Aggregate or policy-level limit rollups are out of scope.

For a claim, the financial response uses these fields:

| Field | Meaning |
|---|---|
| `reserve_amount` | Current reserve amount |
| `paid` | Sum of paid payments |
| `outstanding_reserve` | `max(reserve_amount - paid, 0)` |
| `committed` | Sum of pending payments |
| `coverage_limit` | Policy coverage limit |
| `policy_headroom` | `coverage_limit - paid - outstanding_reserve` |
| `breach` | True when policy headroom is below zero |

## Invariants and assumptions

- `claim.currency` must equal `policy.currency`.
- `paid + pending <= reserve_amount`. `CANCELLED` payments contribute to neither total.
- A reserve update is rejected with 422 when the new reserve is less than `paid + pending`.
- A transition to `CLOSED` or `REJECTED` is rejected with 422 when the claim has any `PENDING` payment. The error message is "pay or cancel pending payments first".
- Closing or rejecting a claim releases the outstanding reserve atomically, setting `reserve_amount = paid`, together with the status change and audit event. This release cannot violate `paid + pending <= reserve_amount` because pending payments are prohibited before the transition.
- A reopened claim starts with zero outstanding reserve until the adjuster sets a new reserve.
- Reserves are stated net of deductible. The deductible remains informational unless a separate rule is added.
- Claim intake (first notice of loss/FNOL) is out of scope; claims are seeded for this assessment.
- `claim.loss_date` must fall within the policy effective period, from `effective_from` through `effective_to`.
- Any reserve, payment, or status change increments `claim.version`.
