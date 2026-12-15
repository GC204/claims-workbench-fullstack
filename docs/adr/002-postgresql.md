# 002 - PostgreSQL

## Context
The application needs relational claims, policies, payments, documents, audit events, idempotency records, and transactional state changes.

## Decision
Use PostgreSQL 16 with Spring Boot and Flyway. Store money with `BigDecimal` values and ISO-4217 currency in service/domain logic.

## Alternatives considered
A document database was considered for faster schema flexibility, but joins and transactional financial/audit updates are less natural. H2 was considered for tests or local simplicity.

## Consequences
PostgreSQL provides constraints, transactions, and straightforward reporting. It adds local setup and migration maintenance. H2 may remain useful for focused tests, but it is not the production-shaped runtime.
