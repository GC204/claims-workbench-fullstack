# 006 - Exposure Model

## Context
Reserve, paid, pending, and policy exposure must be consistent and cannot be aggregated across currencies.

## Decision
Calculate, by claim/currency: `paid = PAID`; `outstanding_reserve = max(reserve - paid, 0)`; `committed = PENDING`; `policy_headroom = coverage_limit - paid - outstanding_reserve`; and `breach = policy_headroom < 0`. Reject reserve updates below `paid + pending`. A `CLOSED` or `REJECTED` transition requires no pending payment, then sets `reserve_amount = paid` and records the release atomically.

## Alternatives
- Summing across currencies: rejected because nominal amounts are not comparable.
- Adding committed to outstanding reserve: rejected because it double counts obligations already covered by reserve.

## Consequences
Financial fields are precise and compatible with decimal-string API DTOs. All UI totals remain grouped by ISO-4217 currency.
