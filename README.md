# ProtectYou Claims Workbench

## Overview

ProtectYou Claims Workbench is a contract-first take-home implementation for an adjuster. It supports a four-stage workflow:

1. **Triage**: review assigned claims, SLA/aging flags, exposure, filters, sorting, and per-currency totals in a server-paged caseload.
2. **Investigate**: open a claim to view claimant, policy, financial exposure, append-only event history, and the ETag-backed claim version.
3. **Decide/Act**: change claim status through the allowed-transition model. The API also implements reserve and payment writes, but there is no reserve/payment UI yet.
4. **Communicate**: the OpenAPI contract defines document and repairer-message operations, but these flows are not implemented in the backend or UI.

The source of truth is [`api/openapi.yaml`](api/openapi.yaml). Angular models and services are generated into `frontend/src/app/api/` with `ng-openapi-gen`.

## Prerequisites

- Java 21
- Maven Wrapper included in `backend/`
- Node.js 22.22.3 or newer
- Docker Desktop or Docker Engine with Docker Compose
- npm

## Quick start

The commands below use the repository root.

### Windows PowerShell

```powershell
docker compose up -d

Set-Location backend
.\mvnw.cmd spring-boot:run
```

In a second terminal:

```powershell
Set-Location frontend
npm install
npm start
```

Open `http://127.0.0.1:4200/caseload`.

### macOS/Linux

```sh
docker compose up -d

cd backend
./mvnw spring-boot:run
```

In a second terminal:

```sh
cd frontend
npm install
npm start
```

Open `http://127.0.0.1:4200/caseload`.

The Angular dev server uses `frontend/proxy.conf.json` to proxy `/api` to `http://localhost:8080`.

## Demo adjusters

| Name | ID |
|---|---|
| Alex Morgan | `00000000-0000-4000-8000-000000000001` |
| Jordan Lee | `00000000-0000-4000-8000-000000000002` |
| Samira Patel | `00000000-0000-4000-8000-000000000003` |

The toolbar selector is persisted in `sessionStorage`; it adds `X-Adjuster-Id` to API requests.

## Two-minute demo

1. Open `/caseload`, select a demo adjuster, and try status/type/currency filters or paging.
2. Enter a claim by clicking a row or pressing Enter on a row.
3. Review the claimant, policy, financial exposure, breach warning, allowed statuses, and event timeline.
4. Click **Change status**, select an allowed status, confirm, and optionally enter a rejection note. The UI waits for the server and reloads the claim and events.
5. To demonstrate stale-edit protection, open the same claim in two tabs. Change it in the first tab, then submit a stale edit in the second tab. The server should return 412; the UI shows **This claim changed since you opened it** and offers Reload.

## Architecture

```mermaid
flowchart LR
    Browser["Angular UI"] -->|"/api proxy"| Proxy["Angular dev proxy"]
    Proxy --> API["Spring MVC ClaimController"]
    API --> Claims["claims services/domain"]
    API --> Exposure["exposure package"]
    Claims --> JPA["Spring Data JPA"]
    Exposure --> JPA
    JPA --> PG["PostgreSQL 16"]
    PG --> Flyway["Flyway migrations and seed"]

    subgraph Backend["Spring Boot modular monolith"]
        API
        Claims
        Exposure
    end
```

Backend packages under `com.protectyou.claims` include `claims`, `policy`, `documents`, `comms`, `exposure`, and `shared`. `documents` and `comms` currently contain the persistence model only (entities and repositories); their endpoints and workers are designed but not implemented.

## API implementation matrix

Status meanings: **IMPLEMENTED** = reachable controller/service behavior; **DESIGNED-ONLY** = contract operation with no implemented controller/repository flow.

| Method and path | Status | UI usage |
|---|---|---|
| `GET /api/v1/adjusters/me/caseload` | IMPLEMENTED | Caseload UI |
| `GET /api/v1/claims/{id}` | IMPLEMENTED | Claim detail UI |
| `POST /api/v1/claims/{id}/status` | IMPLEMENTED | Status dialog UI |
| `PUT /api/v1/claims/{id}/reserve` | IMPLEMENTED | API-only; no UI |
| `GET /api/v1/claims/{id}/events` | IMPLEMENTED | Claim timeline UI |
| `POST /api/v1/claims/{id}/documents` | DESIGNED-ONLY | Not used |
| `GET /api/v1/claims/{id}/documents` | DESIGNED-ONLY | Not used |
| `GET /api/v1/claims/{id}/documents/{documentId}/content` | DESIGNED-ONLY | Not used |
| `POST /api/v1/claims/{id}/payments` | IMPLEMENTED | API-only; no UI |
| `GET /api/v1/claims/{id}/payments` | IMPLEMENTED | API-only; no UI |
| `POST /api/v1/claims/{id}/payments/{paymentId}/status` | IMPLEMENTED | API-only; no UI |
| `POST /api/v1/claims/{id}/messages` | DESIGNED-ONLY | Not used |
| `GET /api/v1/claims/{id}/messages` | DESIGNED-ONLY | Not used |
| `POST /api/v1/messages/{id}/retry` | DESIGNED-ONLY | Not used |

Authentication is the demo `X-Adjuster-Id` header; OIDC and real authorization are out of scope.

## Failure handling

| Scenario | Implemented behavior |
|---|---|
| Concurrent claim edits | `If-Match` carries the quoted claim ETag. A stale version returns 412 Problem Details containing `current_version`. The UI shows stale-edit text and Reload. |
| Partial state/event writes | Claim, event, reserve/payment, and idempotency changes run in the same database transaction. A forced test failure rolls back the claim/event/write state. |
| Duplicate status/financial submission | `Idempotency-Key` records are part of the business transaction. Successful replay returns the stored response; failed transactions leave no reusable-key record. |
| Illegal status move | 409 Problem Details contain `allowed_transitions`. |
| Rejection missing note or pending close/reject | 422 Problem Details; close/reject with pending payment uses `pay or cancel pending payments first`. |
| Caseload stale data | The caseload sends `If-None-Match` and keeps the current page on 304. It also shows last-updated time and Refresh. |
| Slow or failed caseload/request | Signal state shows loading, an empty state, Problem Details on error, and Retry. |
| Partner delivery failure | DESIGNED-ONLY: the repairer-message/outbox proposal is not implemented, so no partner retry state or worker exists. |

## Exposure model

Every exposure calculation is per ISO-4217 currency:

- `paid`: sum of `PAID` payment amounts.
- `outstanding_reserve = max(reserve_amount - paid, 0)`.
- `committed`: sum of `PENDING` payment amounts.
- `policy_headroom = coverage_limit - paid - outstanding_reserve`.
- `breach = policy_headroom < 0`.
- `CANCELLED` payments contribute no financial total.

Committed is a subset of outstanding exposure and is not added to it. The API serializes money as decimal strings; the backend uses `BigDecimal`.

The invariant `paid + pending <= reserve_amount` applies to a claim. Closing or rejecting rejects pending payments, then sets `reserve_amount = paid` and writes the reserve release in the same transaction. Reopening leaves the reserve unchanged.

## Tests

Backend verification:

```powershell
cd backend
.\mvnw.cmd verify
```

macOS/Linux:

```sh
cd backend
./mvnw verify
```

Frontend tests:

```sh
cd frontend
npm test -- --watch=false
npm run build
```

Real test counts at the last run:

- Maven `verify`: **51 tests, 0 failures, 0 errors, 0 skipped**.
- Angular/Vitest: **4 test files, 9 tests passed**.
- OpenAPI: Redocly reports **valid with 0 errors and 0 warnings**.

## Contract and API generation

After changing [`api/openapi.yaml`](api/openapi.yaml):

```sh
cd frontend
npm run gen:api
npm run build
npx @redocly/cli lint ../api/openapi.yaml
```

## Scope cuts and known gaps

- Document upload/list/download endpoints are contract-defined but not implemented.
- Repairer messages and retry endpoints are contract-defined; the outbox ADR is proposed but not implemented.
- Reserve and payment APIs are implemented, but the Angular UI has no reserve/payment controls.
- No real auth/OIDC; `X-Adjuster-Id` is a demo identity stub.
- No foreign-exchange conversion: totals and calculations are always grouped by currency.
- Contract tests, external partner tests, OpenTelemetry/metrics dashboards, and a maintained browser E2E suite are not included.
- Seed data is varied but could use more intentional date distributions and edge cases.
- The Angular app assumes same-origin proxy access. CORS and cross-origin ETag exposure are not configured; if frontend and backend move to different origins, configure CORS and expose `ETag` in `Access-Control-Expose-Headers`.

## Notes

- Backend integration tests use Testcontainers, so Docker must be running for `mvnw verify`.
- The demo mutates seeded claims. To reset to the original seed data: `docker compose down -v` then `docker compose up -d`, and restart the backend.
- The caseload page refetches when it is re-activated (e.g. after changing a claim) and keeps the current rows visible while refreshing.

## Documentation

- [Adjuster workflow](docs/adjuster-workflow.md)
- [Domain model and invariants](docs/domain-model.md)
- [Architecture decision records](docs/adr/)
- [AI working journal](docs/ai-journal.md)
