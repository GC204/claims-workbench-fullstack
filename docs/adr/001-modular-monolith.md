# 001 - Modular Monolith

## Context
The Claims Workbench is a single assessment application with several related domains: claims, policy, documents, communications, and exposure. We need clear boundaries without distributed-system overhead.

## Decision
Use one Spring Boot 3 modular monolith with Maven and Java 21. Model boundaries as `com.protectyou.claims.claims`, `policy`, `documents`, `comms`, `exposure`, and `shared`; keep business logic in services/domain packages. A future service may later own one or more modules when scale or team ownership requires it.

## Alternatives considered
Microservices were considered, but independent deployments, distributed transactions, and operational complexity do not justify the initial scale.

## Consequences
Local development is simpler and database transactions remain available. Module coupling can still increase, so package dependencies and service boundaries need discipline. Splitting a module later will require extracting data ownership and inter-service contracts.
