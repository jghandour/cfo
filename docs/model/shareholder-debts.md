# Shareholder debts

## Scope

- Covered: debts owed to a corporation by its shareholder or a person connected with a shareholder (ITA s. 15(2)(a)–(b),
  (2.1); s. 80.4(2)(a)–(b), (8)), including a trust deemed an individual under s. 104(2)
  (`POST /api/v1/personal/shareholder-debts`, the `personal-shareholder-debts` tool; no page) — each advance's repayment
  window (ITA s. 15(2.6)) and income inclusion (s. 15(2)), each repayment's deductible part (s. 20(1)(j)), and each
  year's deemed interest benefit (s. 80.4(2), via s. 15(9)). No CRA form shows the working, so fields are named after
  the sections.
- Not covered: docs/model/README.md, Scope (including inter-corporate loans between the household's CCPCs, which are
  outside ss. 15(2) and 80.4(2), and foreign affiliates excluded by ss. 15(2.1)(a)–(b), 80.4(8)(a)–(b)).

## Sources

- Income Tax Act ss. 15(2), (2.1), (2.6), (9), 20(1)(j), 80.4(2), (3), (7), (8), 80.5, 104(2), 249(1)(c), 251(1),
  251.1(1); Income Tax Regulations s. 4301 (`src/test/resources/law/`).
- CRA Income Tax Folios S3-F1-C1 (Shareholder Loans and Debts) and S3-F1-C2 (Deemed Interest Benefit on Shareholder
  Loans and Debts), effective April 10, 2025 (`src/test/resources/forms/cra-folio-s3-f1-c1-2025-04.txt`, `-c2-`).
- Prescribed rates by quarter: `reference/tax/prescribed-rates.json` (Reg. 4301(c)).

## How it works

- Debtor and connection (ss. 15(2), (2.1), 80.4(2), (8), 104(2)): `debtor` identifies the borrower (`INDIVIDUAL` or
  `TRUST`, where s. 104(2) deems a trust an individual with a calendar taxation year under s. 249(1)(c); graduated rate
  estate non-calendar taxation years under s. 249(1)(b) have no standalone request field) and whether the borrower is a
  shareholder, does not deal at arm's length with a shareholder (s. 251(1)), or is affiliated with one (s. 251.1(1)).
  Left out on the request, `debtor` defaults to a shareholder `INDIVIDUAL`; when an explicit `debtor` is supplied,
  omitted flags default to false. Each advance may carry its own `connection` tested when that advance was received;
  once an advance is subject to ss. 15(2) and 80.4(2), it stays subject while unpaid even if relationships later change
  (Folio S3-F1-C2 ¶2.32). Advances received while neither a shareholder nor connected still belong to the account's FIFO
  balance and extinguishment order (Folio S3-F1-C1 ¶1.81), with zero s. 15(2) inclusion, zero s. 20(1)(j) deduction, and
  zero s. 80.4(2) interest benefit.
- Repayment window (s. 15(2.6)): closes one year after the end of the corporation's taxation year in which the advance
  was lent — December 31 of the following year for a calendar-year lender, or one year after the first
  `lenderTaxYearEnd` on or after the advance date (Folio S3-F1-C1 Example 1). Every advance is dated when
  `lenderTaxYearEnd` is non-calendar. The income inclusion (s. 15(2)) and interest benefit (s. 80.4(2)) belong to the
  borrower's calendar year.
- Income inclusion and deduction: whatever of a subject advance remains unpaid when its window closes is included in the
  borrower's income for the year it was lent (`advances[].included`; a year before `startDate` is reassessed).
  Repayments dated by the close reduce the advance before inclusion; later repayments of an included amount are
  deductible under s. 20(1)(j), and included amounts bear no s. 80.4(2) benefit (s. 80.4(3)(b)), even before the window
  closes (S3-F1-C1 Example 4). Repayments dated after `endDate` (when there is no `callDate`) settle open windows that
  close after the run (S3-F1-C2 ¶2.34–2.35).
- Ordering and timing: an advance dated after `startDate` is owed and bears interest from the day it is lent (closing
  balance each day); on any day, advances precede repayments. Repayments may not exceed cumulative advances lent by that
  day. A call (`callDate`) repays all remaining debt on that day within any open window; repayments after a call are
  ignored.
- Allocation of repayments (S3-F1-C1 ¶1.81): a repayment naming an advance (`advanceId`, which must be lent by the
  repayment date) repays that advance first up to what is actually owed on it; any excess, or any unnamed repayment,
  goes to the oldest outstanding advance first (by year lent, then date, with opening advances before dated ones of the
  same year; ties broken by Conventions).
- Series of loans and repayments: a repayment marked `partOfASeries` is ignored by ss. 15(2.6) and 20(1)(j). Its
  matching borrowing (`advances[].partOfASeries`) may precede or follow the repayment (S3-F1-C1 ¶1.84–1.85), matched in
  date order (borrowings before repayments on the same day), with a borrowing only matchable by a later series repayment
  before that borrowing's own s. 15(2.6) window closes. Any unreplaced series entry at the run's end (or at a
  borrowing's window close) is refused; the caller splits partial replacements into ordinary and series entries
  (S3-F1-C1 Example 7).
  - On the tax ledger, both the series repayment and its matching borrowing are omitted so the original debt runs on as
    though neither occurred (CRA's administrative position in S3-F1-C1 Example 7, followed because the published example
    binds; the response lists neither).
  - On the actual ledger (`ActualDebts`, for s. 80.4(2)), every repayment extinguishes the named advance (or oldest) on
    its day, and every series borrowing is an actual debt from its day (S3-F1-C2 ¶2.37). Because s. 15(2) did not
    include the series borrowing, s. 80.4(3)(b) does not exempt it, so it bears the interest benefit while outstanding.
    A repayment naming a series borrowing extinguishes it on the actual ledger and falls through to FIFO on the tax
    ledger (carrying Example 7's substitution position).
- Interest benefit (s. 80.4(2)): simple daily interest at the quarterly prescribed rate over the year's days on the
  non-included balance, to the day before each repayment, less interest paid for that year by 30 days after year-end
  (January 30; s. 80.4(2)(e)(i)). `interestPaid` applies only to non-included debt (s. 80.4(3)(b)); late payments or
  excesses do not carry over.

## Readings

- Within a single debt on the actual ledger, an ordinary repayment repays the non-included portion first (consistent
  with s. 15(2.6) leaving the unpaid remainder included), while a series repayment extinguishes the included portion
  first (so the unpaid non-included portion remains subject to s. 15(2) and the series borrowing bears the benefit).
- A repayment naming an advance only repays up to what is actually owed on it (S3-F1-C1 ¶1.81, S3-F1-C2 ¶2.37): what a
  prior series repayment already extinguished on the actual ledger cannot be repaid again by name, staying owed on the
  tax ledger until FIFO reaches it.

## Conventions

- Same-day ties: advances lent the same day (or opening advances from the same year) are repaid smallest first when a
  repayment names no `advanceId` (the owner's choice; response lists advances in this order). S3-F1-C1 ¶1.81 gives no
  tie-breaker and total inclusions/deductions are invariant to the order.

## Rounding

- Following docs/model/conventions.md, A form's precision, each year's benefit is worked exact over the year (summing
  daily `owed × rate` and dividing by the year's days once) and written at the cent, half up (T1 line 13000; nil
  benefits omitted). Included and deductible amounts are exact at the cent as supplied.

## In the projection

- `planning.shareholder.ShareholderDebts` calls the calculator once per plan for each `DUE_FROM_SHAREHOLDER` account
  (its `lenderTaxYearEnd` the corporation's year end, left out for December 31), naming a taxpayer in the plan (either a
  shareholder or another person in the plan; dependants, trusts, and other corporations are refused by
  `ShareholderDebtsRepaid`). It determines `debtor` at the plan's start and each advance's `connection` on the day the
  advance is received (undated opening advances at the plan's start, before any death at day's end) from actual direct
  and indirect holdings on that day across the lending corporation and corporations related to it (s. 251(2)–(3),
  `Associations`, including rollouts, settlements, freezes, prior windings-up, and heirs or estates), corporate
  shareholders' non-arm's-length and affiliated persons (ss. 251(2)(b), 251.1(1)(b)), trust and estate beneficiaries
  (ss. 15(2)(c), 251(1)(b), 251.1(1)(g); a trust's corporate beneficiary by its own non-arm's-length and affiliated
  persons, as a corporate shareholder's), `LifeEvents.isRelatedOn`, and `LifeEvents.affiliatedSpousesOn`: an advance
  received while unrelated and unaffiliated with every shareholder (for example by an ex-common-law partner after
  separation) still enters the receivable account and its cash flows, with zero s. 15(2) inclusion and zero s. 80.4(2)
  interest benefit. It calls the debt on the borrower's death or the corporation's closing (including a post-death
  wind-up, where a living borrower's debt is called and repaid on December 31 rather than distributed in kind — a
  convention avoiding a post-dissolution receivable).
- Advances lent during the plan move cash from the corporation to the borrower's chequing account; repayments move cash
  back; `included` amounts for plan years are booked on T1 line 13000 on December 31 (no reassessment needed). An
  advance lent before the plan's start year whose window closes on or after the start and that is still owed in part
  when it closes (a positive `included` amount) is refused on the dated plan (cannot reassess a pre-plan year); a call
  on or before the window's close counts as a timely repayment under s. 15(2.6).
- Interest paid moves from the borrower's chequing account to the corporation's cash and is the corporation's interest
  income at each of its year ends before it's paid for what accrued to that year end (the year's interest evenly over
  its days) less what an earlier year included, the rest the day paid (s. 12(3); docs/model/corporations.md): a December
  31 corporation's in the earlier of the year it is for and the year paid, a June 30 one's for January to June at
  June 30. What its last year end before the plan's start included is in the opening receivable. After a death that
  calls the debt, interest for the death year paid by January 30 is still accepted under s. 80.4(2)(e)(i) (paid from the
  household's cash-flow account or deducted from an exiting estate); any other post-call interest or unreplaced series
  entry is refused on the dated plan.
- Set-off repayments (`repayments[].setOffAgainst` naming a salary or dividend from the same corporation paid on the
  same day, verified on the dated plan) pay and tax the income in full while deducting the repayment from the receiving
  account so only the net reaches the borrower. A set-off is never part of a series (S3-F1-C1 ¶1.86); share-class
  dividends have no named income to set off (an ordinary repayment on the same day produces identical tax figures).

## Verification

- Meets docs/model/README.md, How each calculator is verified (`coverage + PIT`, outside-in audited, caller-wired).
- Published examples (`ShareholderDebtPublishedExamplesTest`, `src/test/resources/published/shareholder-debts/`): Folio
  S3-F1-C1 Examples 1, 3, 4, 5, 6, and 7 (excluding Paul's separate car loan) and S3-F1-C2 Example 4 Scenario 1.
- Unit suite (`ShareholderDebtCalculatorTest`, `ShareholderDebtRulesAndValidationTest`) covers 95.0% of branches across
  the calculation and validation classes (enforced by `tools/check.sh`) and 94% of PIT mutations (0 uncovered), allowing
  the old `ShareholderDebtModel` differential specification to be retired; what the tests share is
  `ShareholderDebtTestUtils`'s. No case was hand-checked through the endpoint: its one scenario is its wire contract
  (`scenarios/shareholder-debts/wire-contract`), and it has no `invalid-*` scenario.
