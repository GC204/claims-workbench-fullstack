# 006 - Exposure Model

## Context
Claims need consistent reserve, paid, pending, and policy-limit calculations without cross-currency errors or double counting.

## Decision
For each claim/currency: `paid` is the sum of `PAID` payments; `outstanding_reserve = max(reserve_amount - paid, 0)`; `committed` is the sum of `PENDING` payments; `policy_headroom = coverage_limit - (paid + outstanding_reserve)`; `breach` is true when `policy_headroom < 0`. Under the invariants, `policy_headroom = coverage_limit - reserve_amount`, and `max(..., 0)` is defensive. Require `paid + pending <= reserve_amount`, and reject any reserve below `paid + pending`. Committed is a subset of outstanding exposure, not an additional amount. A transition to `CLOSED` or `REJECTED` is rejected with 422 if any payment is `PENDING` (message: "pay or cancel pending payments first"). Closing or rejecting then sets `reserve_amount = paid` and releases outstanding reserve atomically with the status change and audit event. API money is a decimal string (`DecimalAmount`); the backend uses `BigDecimal`. Rollups are per-currency only, reserves are net of deductible, `coverage_limit` is per claim, and reopening leaves the reserve unchanged because closed/rejected claims already set it to paid.

## Alternatives considered
Cross-currency summing was considered but is misleading. Treating committed as additive to outstanding reserve was also considered, but it would double count pending obligations already covered by the reserve.

## Consequences
Exposure is explicit and safe, but callers must group totals by ISO-4217 currency and the UI must not sort nominal amounts across currencies. Policy deductibles remain informational unless a later rule changes them.
