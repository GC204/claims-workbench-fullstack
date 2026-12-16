# 003 - Angular Signals and Angular Material

## Context
The UI needs caseload filters, pagination, claim timelines, and guarded status actions in a dense adjuster workflow.

## Decision
Use latest Angular with standalone components, signals, strict TypeScript, routing, and Angular Material. Use generated OpenAPI models and services.

## Alternatives
- React: rejected for avoiding a second framework model; Angular integration is already part of the planned stack.
- NgModules: rejected in favor of standalone components.

## Consequences
Component state is explicit and framework-aligned. Material bundle and theme costs apply, and custom claims styling remains necessary.
