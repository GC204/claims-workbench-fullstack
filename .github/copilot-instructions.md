# ProtectYou Claims Workbench - Standing Rules

- Stack: Java 21, Spring Boot 3 modular monolith (Maven), PostgreSQL 16, Flyway, Angular (latest, standalone components, signals), and Angular Material.
- Contract-first: `/api/openapi.yaml` is the source of truth. Backend and frontend must conform to it.
- Backend packages: `com.protectyou.claims.{claims, policy, documents, comms, exposure, shared}`.
- Business logic lives in services/domain packages, never in controllers.
- Money = `BigDecimal amount + ISO-4217 currency`; never sum across currencies.
- All state changes that write an audit event must be in one transaction.
- Errors use RFC 7807 Problem Details.
- Every feature needs tests: unit tests for logic and integration tests for database and transaction behavior.
- Prefer simple, idiomatic, readable code. No speculative abstractions.
- If an instruction is ambiguous, stop and ask rather than guessing.
