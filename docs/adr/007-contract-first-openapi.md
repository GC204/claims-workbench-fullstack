# 007 - Contract-First OpenAPI

## Context
The backend and Angular frontend must share a precise API, including money, status transitions, ETags, errors, uploads, and async messages.

## Decision
Treat `/api/openapi.yaml` as the source of truth. Keep backend and frontend conformant and generate a typed frontend client from the contract. Use `application/problem+json` Problem Details for errors. Money as decimal strings and removal of per-operation auth parameters were chosen to keep generated clients precise and auth consistent with the `AdjusterHeader` apiKey security scheme.

## Alternatives considered
Code-first API generation was considered, as was keeping separate hand-written backend and frontend types.

## Consequences
Generated types catch contract drift early and document behavior in one place. Generated-client setup and contract changes require regeneration and rebuilds, and large response models can add generated build complexity.
