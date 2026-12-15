# Adjuster Workflow

The Workbench is organized around an adjuster's four-stage workday. The workload view is the entry point for every stage and each stage should lead directly to a focused claim screen.

## 1. Triage

**Adjuster goal:** Review claims that are time-sensitive or have exposure risk and decide what requires attention first. The caseload is "my claims only"; assignment is out of scope.

**What the adjuster needs to see**

| Signal | Definition |
|---|---|
| `days_since_reported` | Completed 24-hour periods since `reported_date`; used to identify aging reports |
| `exposure_breach` | True when policy headroom is below zero |
| `awaiting_repairer_age` | Days spent in `AWAITING_REPAIRER` |
| Priority | A workload ordering derived from `exposure_breach` and aging signals |

**Screen:** Caseload

**API:** `GET /api/v1/adjusters/me/caseload`

The caseload supports `status`, `market`, `type`, `currency`, and `flag` filters; sorting; paging; per-currency totals; and an ETag for cache/freshness checks. Generating the ETag scans the filtered set, so the cost scales with the number of matching claims even when the requested page is small. The fingerprint and page are read in one repeatable-read transaction. The `flag` values are `EXPOSURE_BREACH`, `AWAITING_REPAIRER_AGED`, and `REPORTED_AGED`. Supported sort values include `reported_date_desc`, `reported_date_asc`, `exposure_desc`, and `awaiting_repairer_age_desc`. `exposure_desc` sorts by nominal amount and is only meaningful with a `currency` filter.

The default SLA thresholds are 7 completed 24-hour periods for `REPORTED_AGED` and 3 completed 24-hour periods for `AWAITING_REPAIRER_AGED`. They are configurable with `claims.caseload.sla.reported-aged-days` (`CASELOAD_REPORTED_AGED_DAYS`, default `7`) and `claims.caseload.sla.awaiting-repairer-aged-days` (`CASELOAD_AWAITING_REPAIRER_AGED_DAYS`, default `3`). `awaiting_repairer_age` is measured from the latest claim event whose `to` status is `AWAITING_REPAIRER`; when no such entry event exists, it falls back to `reported_date`. For claims outside `AWAITING_REPAIRER`, the age is zero.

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
- `claimant_name` for quick claimant identification
- Allowed next statuses
- A clear stale-data warning when the claim version changes

**Screen:** Claim detail

**API:** `GET /api/v1/claims/{id}`

Supporting calls:

- `GET /api/v1/claims/{id}/events`
- `GET /api/v1/claims/{id}/documents`
- `GET /api/v1/claims/{id}/payments`
- `GET /api/v1/claims/{id}/documents/{documentId}/content`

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
| List payments | `GET /api/v1/claims/{id}/payments` |
| Mark a pending payment PAID or CANCELLED | `POST /api/v1/claims/{id}/payments/{paymentId}/status` |

Status and reserve writes require the current ETag or claim `version` and must write the related audit event in the same transaction. Status writes also require an idempotency key. Illegal transitions return `409`; stale versions return `412`.

Payment creation is always `PENDING`. A write is rejected with `422` when paid + pending + the new amount would exceed `reserve_amount`. Payments remain PENDING until a separate status action marks them `PAID` or `CANCELLED`; only PENDING payments can change status.

## 4. Communicate

**Adjuster goal:** Send a repairer update and attach evidence or correspondence without blocking claim work.

**What the adjuster needs to see**

- Repairer message history
- Delivery state: `QUEUED`, `SENT`, or `FAILED`
- Retry availability for failed work
- Document metadata, upload type, size, and storage status

**Screen:** Communications and documents panel

| Action | API |
|---|---|
| Upload a document | `POST /api/v1/claims/{id}/documents` |
| List documents | `GET /api/v1/claims/{id}/documents` |
| Download document content | `GET /api/v1/claims/{id}/documents/{documentId}/content` |
| Queue a repairer message | `POST /api/v1/claims/{id}/messages` |
| List repairer messages | `GET /api/v1/claims/{id}/messages` |
| Retry a repairer message | `POST /api/v1/messages/{id}/retry` |

Message submission is asynchronous: it returns `202 Accepted` with `QUEUED` status. Document uploads are synchronous and are limited to PDF, JPEG, and PNG content types with a 25 MB maximum file size.

## Workflow-to-Screen-and-API Summary

| Stage | Screen | Primary endpoint | Primary adjuster decision |
|---|---|---|---|
| Triage | Caseload | `GET /api/v1/adjusters/me/caseload` | What needs attention first? |
| Investigate | Claim detail | `GET /api/v1/claims/{id}` | What is known and what is the current exposure? |
| Decide/Act | Claim actions | `POST` and `PUT` claim endpoints | Is the next status or financial action valid? |
| Communicate | Communications and documents | `/documents` and `/messages` endpoints | What evidence or update should be sent? |
