# 002 - PostgreSQL

## Context
Claims, policies, payments, audit events, and idempotency need constraints and atomic writes.

## Decision
Use PostgreSQL 16, Spring Data JPA, and Flyway. Store money as `BigDecimal` plus an ISO-4217 currency and use database constraints where invariants are structural.

## Alternatives
- H2: useful for some tests, but it does not represent the same local PostgreSQL operational setup.
- Document database: rejected because joins and transactional updates are less natural.

## Consequences
PostgreSQL gives transactions and referential integrity at modest local-operational cost. Schema changes require Flyway migrations and test verification.
