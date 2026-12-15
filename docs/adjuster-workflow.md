# Adjuster Workflow

The Workbench is organized around an adjuster's four-stage workday. The workload view is the entry point for every stage and each stage should lead directly to a focused claim screen.

## 1. Triage

**Adjuster goal:** Identify work that is unowned or time-sensitive and decide what requires attention first.

**What the adjuster needs to see**

| Signal | Definition |
|---|---|
| `days_since_reported` | Calendar or business days since `reported_date`; used to identify aging reports |
| `flag_unassigned` | True when `assigned_adjuster` is absent |
| `flag_exposure_breach` | True when policy headroom is below zero |
| `awaiting_repairer_age` | Days spent in `AWAITING_REPAIRER` |
| Priority | A workload ordering derived from `flag_exposure_breach`, age, and `flag_unassigned` |

**Screen:** Caseload

**API:** `GET /api/v1/adjusters/me/caseload`

The caseload supports `status`, `market`, `type`, and `flag` filters; sorting; paging; per-currency totals; and an ETag for cache/freshness checks.

## 2. Investigate

**Adjuster goal:** Understand the claim, policy, claimant, loss, documents, financial position, and history.

**What the adjuster needs to see**

- Claim details and current status
- Claimant and policy information
- Coverage limit, deductible, currency, and effective dates
- Loss and reported dates
- Claim documents and append-only event history
- Current reserve and payments
- Outstanding reserve, committed amount, policy headroom, and breach status
- Allowed next statuses
- A clear stale-data warning when the claim version changes

**Screen:** Claim detail

**API:** `GET /api/v1/claims/{id}`

Supporting calls:

- `GET /api/v1/claims/{id}/events`
- `GET /api/v1/claims/{id}/documents`

## 3. Decide/Act

**Adjuster goal:** Record reserves and payments, and move the claim through a valid lifecycle transition.

**What the adjuster needs to see**

- The current claim version
- Allowed next statuses
- The effects of reserve and payment changes on exposure
- Policy headroom and breach status
- Validation and conflict errors before a write is accepted

**Screen:** Claim actions panel

| Action | API |
|---|---|
| Change claim status | `POST /api/v1/claims/{id}/status` |
| Replace the reserve | `PUT /api/v1/claims/{id}/reserve` |
| Create a payment | `POST /api/v1/claims/{id}/payments` |

Status and reserve writes require the current ETag or claim `version` and must write the related audit event in the same transaction. Status writes also require an idempotency key. Illegal transitions return `409`; stale versions return `412`.

## 4. Communicate

**Adjuster goal:** Send a repairer update and attach evidence or correspondence without blocking claim work.

**What the adjuster needs to see**

- Repairer message history
- Delivery state: `QUEUED`, `SENT`, or `FAILED`
- Retry availability for failed or queueable work
- Document metadata, upload type, size, and storage status

**Screen:** Communications and documents panel

| Action | API |
|---|---|
| Upload a document | `POST /api/v1/claims/{id}/documents` |
| List documents | `GET /api/v1/claims/{id}/documents` |
| Queue a repairer message | `POST /api/v1/claims/{id}/messages` |
| List repairer messages | `GET /api/v1/claims/{id}/messages` |
| Retry a repairer message | `POST /api/v1/messages/{id}/retry` |

Message submission is asynchronous: it returns `202 Accepted` with `QUEUED` status. Document uploads are synchronous and are limited to an explicit allowlist of content types and a maximum file size.

## Workflow-to-Screen-and-API Summary

| Stage | Screen | Primary endpoint | Primary adjuster decision |
|---|---|---|---|
| Triage | Caseload | `GET /api/v1/adjusters/me/caseload` | What needs attention first? |
| Investigate | Claim detail | `GET /api/v1/claims/{id}` | What is known and what is the current exposure? |
| Decide/Act | Claim actions | `POST` and `PUT` claim endpoints | Is the next status or financial action valid? |
| Communicate | Communications and documents | `/documents` and `/messages` endpoints | What evidence or update should be sent? |
