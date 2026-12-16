# 007 - Contract-First OpenAPI

## Context
The backend and Angular client share resources, money formats, headers, status transitions, and RFC 7807 errors.

## Decision
Treat `api/openapi.yaml` as the API source of truth and regenerate Angular models/services with `ng-openapi-gen`. Return `application/problem+json` errors and serialize money as decimal strings.

## Alternatives
- Code-first generation: rejected because it can obscure the cross-client contract.
- Hand-written frontend types: rejected because contract drift would be easier.

## Consequences
The contract catches shape drift and centralizes endpoint behavior. Contract, generated client, backend, and frontend changes must be reviewed together.
