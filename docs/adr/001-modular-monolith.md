# 001 - Modular Monolith

## Context
A single claims application has related but distinct domains. Distributed services would add cost without a demonstrated scale need.

## Decision
Use Java 21 and Spring Boot 3 as one Maven modular monolith. Use `com.protectyou.claims.{claims,policy,documents,comms,exposure,shared}` and keep business rules in services/domain packages.

## Alternatives
- Microservices: rejected for distributed deployment and transaction complexity.
- One package with no boundaries: rejected for weak domain separation.

## Consequences
Deployment and local database transactions remain simple. Package boundaries still require discipline; later service extraction would require data ownership and API changes.
