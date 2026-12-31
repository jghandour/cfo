---
title: GIFI financial statements
order: 3
operations:
  - accounting-gifi
  - accounting-gifi-years
---

Maps cent-exact corporate book balances by four-digit GIFI code (`POST /api/v1/accounting/gifi`) into whole-dollar T2
Schedule 100 (Balance Sheet) and Schedule 125 (Income Statement) for non-farming corporations without extraordinary
items, independent of any financial plan.

Multiple entries sharing a GIFI code in the same section are summed at cent precision before rounding to whole dollars.
Unbalanced books at cent precision, computed total/subtotal codes, extraordinary-item line 9975, and codes duplicated
across Schedule 100 or Schedule 125 sections are refused. Any whole-dollar rounding difference between total assets and
total liabilities and equity is absorbed into `roundingLine` (Retained Earnings by default) so Schedule 100 balances.

## Fields

- `GifiRequest.assets`: Required cent-exact asset book balances mapped to four-digit GIFI codes (Schedule 100).
- `GifiRequest.liabilities`: Cent-exact liability book balances mapped to four-digit GIFI codes (Schedule 100). Defaults
  to an empty list when omitted.
- `GifiRequest.equity`: Cent-exact equity book balances mapped to four-digit GIFI codes (Schedule 100). Defaults to an
  empty list when omitted.
- `GifiRequest.revenue`: Cent-exact revenue book balances mapped to four-digit GIFI codes (Schedule 125). Defaults to an
  empty list when omitted.
- `GifiRequest.expenses`: Cent-exact pre-tax expense book balances mapped to four-digit GIFI codes (Schedule 125).
  Defaults to an empty list when omitted.
- `GifiRequest.incomeTaxes`: Current and future income tax provisions (Schedule 125), deducted from net income before
  taxes to reach net income after taxes. Defaults to an empty list when omitted.
- `GifiRequest.roundingLine`: Four-digit GIFI code on Schedule 100 that absorbs any whole-dollar rounding difference so
  total assets equal total liabilities and equity. Defaults to Retained Earnings (`3600`); must match a code present in
  `equity`, `liabilities`, or `assets` even when books already balance in whole dollars.
- `GifiRequest.schedule1LineA`: Optional T2 Schedule 1 line A (net income or loss after taxes and extraordinary items,
  whole dollars) to reconcile against Schedule 125 net income.
- `GifiRequest.GifiLine.code`: Four-digit CRA GIFI detail code (computed total lines are refused).
- `GifiRequest.GifiLine.amount`: Cent-exact book amount for this GIFI code.
