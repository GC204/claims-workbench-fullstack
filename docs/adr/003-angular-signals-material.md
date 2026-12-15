# 003 - Angular Signals and Angular Material

## Context
The adjuster UI is dense and form-heavy: caseload filters, claim details, status transitions, reserves, payments, documents, and repairer messages need consistent local state and validation.

## Decision
Use the latest Angular with standalone components, signals, and Angular Material. Signals will manage component state and Angular Material will provide accessible, consistent forms and tables.

## Alternatives considered
React was considered, but Angular's integrated tooling and type conventions provide a more coherent single-framework choice for this form-heavy assessment.

## Consequences
Code is structured with standalone components and explicit signal-driven state. Angular's framework and Material styling add dependency and upgrade cost, and some Material customization may be needed for a claims-focused dense layout.
