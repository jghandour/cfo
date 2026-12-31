---
title: Reconciling a corporate return
order: 1
operations:
  - accounting-reconcile
  - accounting-reconcile-years
  - books-list
  - books-get
  - books-put
  - books-delete
---

Reconciles a standalone corporate tax return (`POST /api/v1/accounting/reconcile`) against figures from a filed or draft
T2 return, independent of any financial plan, and returns each corporation's `nextOpening` balances for the following
year. Local corporate books can be listed, read, saved, and deleted under `books/` via `/api/v1/books` (not committed to
git).

Not covered: follows the [Corporate tax](../corporate/corporate.md) calculator's scope.

Each compared line reports `difference = filed - calculated` (positive when the filed return is higher than calculated,
negative when lower). `matched` is `true` when no checked line differed; check `linesChecked` to distinguish a verified
match from an omitted or empty `filed` entry.

## Fields

- `ReconcileRequest.taxReturn`: Standalone corporate tax return (`CorporateTaxRequest`) to run through the corporate tax
  calculator.
- `ReconcileRequest.filed`: Optional map keyed by corporation id holding any filed or draft T2 figures to cross-check.
  Omitted lines are skipped.
- `FiledReturn.netIncome`: T2 line 300 — Net income or (loss) for income tax purposes (whole dollars).
- `FiledReturn.taxableIncome`: T2 line 360 — Taxable income (whole dollars).
- `FiledReturn.smallBusinessDeduction`: T2 line 430 — Small business deduction (whole dollars).
- `FiledReturn.federalPartITax`: T2 line 700 — Part I tax payable (whole dollars).
- `FiledReturn.partIVTax`: T2 line 712 — Part IV tax payable (whole dollars).
- `FiledReturn.provincialTax`: T2 line 760 — Net provincial or territorial tax payable (whole dollars).
- `FiledReturn.totalTax`: T2 line 770 — Total tax payable (whole dollars).
- `FiledReturn.dividendRefund`: T2 line 784 — Dividend refund (whole dollars).
- `FiledReturn.instalmentsPaid`: T2 line 840 — Tax instalments paid (cents). Supply
  `taxReturn.corporations[].actualInstalments` to reconcile actual instalments paid; otherwise the calculator uses
  scheduled instalments.
- `FiledReturn.balance`: T2 Balance — Balance payable or refund (cents). Excludes Part III tax on excessive capital
  dividend elections (s. 184(2)).
- `FiledReturn.endingErdtoh`: T2 line 530 — Eligible RDTOH at the end of the year, before this year's dividend refund
  (whole dollars).
- `FiledReturn.endingNerdtoh`: T2 line 545 — Non-eligible RDTOH at the end of the year, before this year's dividend
  refund (whole dollars).
- `FiledReturn.endingGrip`: Schedule 53 line 590 — GRIP at the end of the tax year (whole dollars).
- `FiledReturn.endingCda`: Schedule 89 line 430 — CDA balance, floored at zero on the schedule (whole dollars).
- `FiledReturn.endingNonCapitalLosses`: Schedule 4 line 180 — Closing non-capital losses carried forward (whole
  dollars).
- `FiledReturn.endingCapitalLosses`: Schedule 4 line 280 — Closing capital losses in full (before the inclusion rate)
  carried forward (whole dollars).
