# Accounting

## Scope

- Covered: what happened in a corporation's books and returns, independent of any financial plan (using `common` and the
  corporate calculators only): T2 reconciliation (`accounting.reconcile`), filings and minute book compliance
  (`accounting.compliance`), GIFI financial statements (`accounting.gifi`), and local corporate books storage
  (`/api/v1/books`).
- Not covered: `src/main/resources/scope/accounting-reconcile.json`,
  `src/main/resources/scope/accounting-compliance.json`, `src/main/resources/scope/accounting-gifi.json`, and
  docs/model/README.md, Scope (follows [corporate-tax.md](corporate-tax.md)).

## Sources

- Income Tax Act ss. 83(2), 83(3), 84(3), 85(1), 85(6), 89(14), 150(1)(a), 233.3(1), (3), and Income Tax Regulations ss.
  201(1)(a), 205(1)–(2), 2101(b)–(e) (`src/test/resources/law/ita-2026-11-12.xml`, `itr-2026-11-12.xml`).
- Interpretation Act s. 28(c) (`src/test/resources/law/interpretation-act-2025-07-24.xml`).
- Ontario Business Corporations Act (OBCA) ss. 23(4), 24(3), 32(1)–(2), 35(1), 38(1), (3), 54(1), (3), 140.2(1), (3),
  (4), 141(1)–(2), 168(1), (5), 171(1), 193(1), (4), 237, 238
  (`src/test/resources/law/on-business-corporations-act-2026-11-30.txt`).
- CRA T2 return, Schedules 4, 9, 50, 53, 89, 100, and 125, Guide RC4088 (General Index of Financial Information), and
  Forms T5 Summary, T1135, T2054, and T2057.

## How it works

### T2 reconciliation (`accounting.reconcile`)

`POST /api/v1/accounting/reconcile` runs `CorporateTaxCalculator` on a standalone `CorporateTaxRequest` and compares
each corporation's calculated T2 and schedule lines against any optional `FiledReturn` figures supplied by the caller:

- T2 lines `300`, `360`, `430`, `700`, `712`, `760`, `770`, `784`, `840`, `Balance`, `530` (ERDTOH before this year's
  dividend refund), and `545` (NERDTOH before this year's dividend refund).
- Schedule 53 line `590` (closing GRIP), Schedule 89 line `430` (closing CDA balance, floored at zero as on the form),
  Schedule 4 line `180` (closing non-capital losses), and Schedule 4 line `280` (closing capital losses in full, 100%
  basis).

Each line entered is compared with `difference = filed - calculated` (positive when the filed return is higher than
calculated, negative when lower). Lines left blank are skipped. `matched` is `true` when no checked line differed;
callers inspect `linesChecked` to distinguish a verified match from an omitted or empty `filed` return. Each
corporation's `nextOpening` balances are returned alongside the comparisons so the actual closing pools can be carried
into the next tax year or into a plan's opening.

### Filings and minute book compliance (`accounting.compliance`)

`POST /api/v1/accounting/compliance` evaluates a standalone corporation's taxation year and events and returns two
structured lists, each with statutory citations and holiday-adjusted `DueDay` values (`TimeLimits`):

- **Tax filings (`filings`)**:
  - **T2 return** (ITA s. 150(1)(a)): due within six months after `taxYearEnd` (`TaxYear.monthsAfterEnd`; see
    [corporate-tax.md](corporate-tax.md) on Interpretation Act s. 28(c) for month-end dates such as June 30 → December
    30).
  - **T2 Schedule 50** (private-corporation shareholders owning 10% or more) and **T2 Schedule 9** (related or
    associated corporations): due with the T2 when applicable.
  - **Form T1135** (ITA s. 233.3(1), (3)): required when `specifiedForeignPropertyCost` exceeds $100,000, due with the
    T2.
  - **T5 slips and T5 Summary** (ITR ss. 201(1)(a), 205(1)–(2)): triggered by taxable dividends (eligible or
    non-eligible) or ITA s. 84(3) deemed dividends on share redemptions (`redemptionProceeds > paidUpCapital`), grouped
    by calendar year of payment; assumes Canadian-resident recipients (non-residents take NR4 under ITR s. 202) and does
    not model s. 83(2) capital dividend elections on s. 84(3) deemed dividends. Due on the last day of February of the
    following calendar year, or within 30 days of `discontinuanceDate` for payments on or before `discontinuanceDate`
    when earlier.
  - **Form T2054** (ITA s. 83(2)): triggered by each capital dividend, due on or before the earlier of `payableDate` and
    `paidDate` (with certified directors' resolution/authorization and CDA computation schedule under ITR s. 2101(b),
    (c), (d); late elections under s. 83(3) also require s. 2101(e)).
  - **Form T2057** (ITA s. 85(1), (6)): triggered by a `SECTION_85` estate freeze, due on or before the earliest
    filing-due date of any party to the election (`earliestPartyFilingDueDate`).
- **Minute book entries (`minuteBookEntries`)**:
  - Federal tax-law records: **eligible dividend designation** written shareholder notice at the time of payment (ITA s.
    89(14), no holiday roll-forward) and **capital dividend election** certified directors' resolution/authorization and
    CDA schedule (ITR s. 2101(b), (c), (d); plus (e) for late s. 83(3) elections).
  - Provincial corporate-law resolutions, registers, and statutory deadlines via `ProvincialCompliance`
    (`OntarioCompliance` under the OBCA, deadlines adjusted under Ontario holidays): annual ISC register review (s.
    140.2(3)), dividends & solvency (s. 38(1), (3)), redeemable-share redemptions & solvency (s. 32(1), (2)), stated
    capital reduction (s. 35(1)), securities register update on redemptions (s. 141(1); note a redemption changing
    significant-control ownership also triggers a conditional 15-day ISC register update under s. 140.2(1), (4)),
    articles of amendment (s. 168(1), (5), 171(1)), share exchange directors' resolution & FMV determination (s. 23(4),
    24(3)), share certificates or uncertificated notices (s. 54(1), (3)), securities & transfers register on estate
    freeze (s. 141(1), (2)), 15-day ISC register update (s. 140.2(1), (4)), and voluntary dissolution & Articles of
    Dissolution (s. 237, 238) or voluntary winding-up (s. 193(1) + 10-day Director notice s. 193(4)).

### GIFI financial statements (`accounting.gifi`)

`POST /api/v1/accounting/gifi` maps cent-exact corporate book balances by 4-digit GIFI code into whole-dollar T2
Schedule 100 (Balance Sheet) and Schedule 125 (Income Statement):

- Unbalanced books at cent precision (`sum(assets) != sum(liabilities) + sum(equity)`) are rejected with a 400
  validation error.
- Schedule 125 (non-farming corporations without extraordinary items) sums rounded revenue (line `8299`) and pre-tax
  expenses (line `9368`) to net income before taxes (line `9970`), deducts optional `incomeTaxes` (lines `9990`/`9995`)
  to reach net income after taxes (line `9999`), and when `schedule1LineA` is provided, reports
  `difference = schedule1LineA - netIncome` and `matched`.
- Computed GIFI total and subtotal codes from CRA Guide RC4088 (including `2599`, `3499`, `3620`, `3640`, `8299`,
  `9368`, `9970`, `9999`, and section subtotals) and codes appearing in more than one Schedule 100 or Schedule 125
  section are rejected.

### Local corporate books (`/api/v1/books`)

Standalone corporate books JSON files are stored in the git-ignored `books/` folder (configurable via
`financial.books.folder` and `financial.books.enabled`), mirroring `plans/` via `LocalBooksController` and shared
`LocalJsonFiles`.

## Conventions

- **GIFI rounding plug**: any post-rounding balance sheet difference between total assets (line `2599`) and total
  liabilities and equity (line `3640`) is absorbed into `roundingLine` (Retained Earnings, GIFI `3600`, by default;
  caller-overridable to any code present in `equity`, `liabilities`, or `assets`). The owner chose Retained Earnings
  (`3600`) as the default over a hardcoded cash or miscellaneous expense line, with an optional override field for
  accountants who prefer another minor line. When the rounded lines already balance without adjustment,
  `roundingLineApplied` is omitted (`null`).
- **Form T2057 default due date**: when `earliestPartyFilingDueDate` is omitted, it defaults to the earlier of the T2
  due date and April 30 of the year following the freeze (for a living, non-self-employed individual).

## Rounding

- **T2 reconciliation**: each entered line is compared at the form's precision (dollars or cents;
  docs/model/conventions.md, A form's precision).
- **GIFI financial statements**: multiple book entries sharing a GIFI code in the same section are summed at cent
  precision before rounding half-up to whole dollars (`Money.roundedToDollar()`).

## Verification

- Meets docs/model/README.md, How each calculator is verified: all three calculators (`ReconcileCalculator`,
  `ComplianceCalculator`, and `GifiCalculator`) are verified via JaCoCo branch coverage (>= 95%) and PIT mutation
  testing (`ReconcileCalculatorTest`, `ComplianceCalculatorTest`, and `GifiCalculatorTest`), with endpoint wire-contract
  and `invalid-*` scenarios under `src/test/resources/scenarios/accounting-reconcile/`, `accounting-compliance/`, and
  `accounting-gifi/`. Exclusions live in `src/main/resources/scope/accounting-reconcile.json`,
  `accounting-compliance.json`, and `accounting-gifi.json`.
