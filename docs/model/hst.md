# HST

## Scope

- Not covered: `src/main/resources/scope/hst.json`, the calculator's own exclusions (charities, public institutions,
  non-profits and listed financial institutions; exempt supplies and mixed use; imports and self-assessed tax; other
  zero-rated supplies; point-of-sale rebates; bad debts; leased passenger vehicles; rebates on the return; the
  electronic return's optional lines and schedules; agents; new registrants; an individual's June 15 return; a vehicle
  bought not at arm's length; supplies made in another province; and the request fields the projection leaves to
  standalone callers); and docs/model/README.md, Scope (the household's own corporations, provinces other than Ontario).
- Meals and entertainment (ETA s. 236(1)) and passenger vehicle capital cost limits (ETA s. 201) are modelled.

## Sources

- Excise Tax Act ss. 123(1), 148, 165-169, 201, 221(2)(b), 227, 228(4), 236-238, 240, 242-251; Streamlined Accounting
  (GST/HST) Regulations ss. 2, 15-18, 21.1-21.4; Income Tax Regulations s. 7307(1)(b), (1.1); Interpretation Act ss. 26,
  28, 35(1) (stored in `src/test/resources/law/`).
- CRA guides RC4022 (Rev. 25, `forms/rc4022-2025.txt`, covering GST34 lines 101-116 and Form GST20) and RC4058 (Rev. 25,
  `forms/rc4058-2025.txt`, Quick Method).
- Reference data: `reference/tax/hst/reporting.json`, `reference/tax/hst/on.json`, and
  `reference/tax/passenger-vehicles.json`.

## How it works

- `HstCalculator.compare(HstRequest)` evaluates one fiscal year of a registrant in its province across all three
  accounting methods, reporting periods, and small-supplier status:
- **Regular method (ETA ss. 165, 169, 201, 236(1))**: Computes GST34 lines 101 (sales, exports, basic groceries), 103
  (tax on taxable sales, excluding real property sold to registrants, s. 221(2)(b)), 104 (50% of meals ITCs; 20% for
  long-haul truck drivers), 106 (ITCs on all purchases, passenger vehicles capped at their capital cost limit), 105,
  108, and 109.
- **Quick method (Streamlined Accounting Regs. Part IV)**: Tests eligibility against the $400,000 total threshold (ss.
  2(3), 15(3), 16(1)), selects the remittance rate (goods-for-resale 4.4% if goods for resale are at least 40% of the
  basic threshold, else 8.8% services in Ontario, s. 15(5)), and computes RC4058's GST34 lines: 101 (net specified
  supplies with tax, s. 15(5.1)), 103 (Step 1: line 101 × remittance rate; Step 2: full tax on real property and capital
  asset sales, s. 17(1) B), 106 (capital property ITCs, C), and 107 (1% credit on the first $30,000, D). Determines when
  a prior election ends (`QuickElection.window`: after the first fiscal quarter holding a reporting period under s.
  16(2)(c), at the prior period's rate under s. 15(6); or at last year-end for an annual filer under s. 16(2)(b)),
  verifying prior `electionThresholdPeriods` (annualized `× 365 / C`, s. 2(3)), and applies the regular method to
  remaining periods.
- **Simplified method (Part V.1)**: Tests $1,000,000 supplies / $4,000,000 tax-included purchases eligibility (ss. 21.1,
  21.2(1)), detects mid-year termination (s. 21.2(2)), and computes ITCs (s. 21.3) and GST34 lines 101-109.
- **Reporting periods, returns, and instalments (ETA ss. 237-238, 245-249)**: Determines the reporting period from an
  active election, carried-over `priorPeriod`, or threshold ($1.5M annual optional, $6M monthly mandatory), handles
  shortened annual periods (s. 248(2)(b), (3)), and computes instalments (s. 237), annual lines 109-115, and due/payment
  dates (past federal holidays via `TimeLimits`). When `months` (12 fiscal months) are provided, produces each reporting
  period's own GST34 return (`reporting.periods[].gst34`), allocating the quick method's $30,000 1% credit sequentially
  across periods and placing the s. 236(1) meals recapture in the year's first reporting period only if that period is
  regular-method (prior year's under s. 236(1.1)(c), or this year's for an annual period under (b); none when the first
  reporting period is quick-method, s. 227(6)). Part-year quick-method elections without `months` follow the same rule.
  Year totals are the sums of the period returns.
- **Small supplier test (ETA s. 148)**: Evaluates consecutive calendar quarters of taxable supplies (with associates)
  against $30,000.
- **Method selection**: `DefaultHstCalculator` takes the quick method's election given (`Elected`: dated by an election
  window, or `quickMethodElected`, ETA s. 227); when `quickMethodElected` is omitted, `ElectingHstCalculator` chooses it
  by the request's `policy.quickMethod` (`LEAST_TAX`, the only one: elected if allowed and its net tax is lower than the
  regular method's) and writes the choice in the response's `elections` (GST74, `ELECTED` or `NOT_ELECTED`, the policy).

## Readings

- **Three distinct supply-test bases**:
  - *Quick method total threshold ($400,000, Regs. s. 2(3))*: Prior four fiscal quarters' taxable supplies wherever made
    **with HST** (exports and basic groceries in; own and associates' real property and capital asset sales out). *Basic
    threshold for the 40% goods rate (s. 2(2), 15(5)(a))*: Own supplies made in Canada with HST, including exports (Part
    V Schedule VI) but excluding basic groceries (Part III Schedule VI), real property/capital sales, and associates
    (`basicThresholdSupplies` ≤ `priorRevenue` where both are last fiscal year's).
  - *Simplified method ($1,000,000, s. 21.1(1))*: Consideration only (no HST), prior fiscal year supplies wherever made
    (exports and non-real-property capital assets in; financial services and capital real property out). Purchase
    threshold ($4,000,000, s. 21.1(3)(b)) includes HST and is not annualized for short years.
  - *Reporting periods ($1,500,000 / $6,000,000, ETA s. 249(1))*: Consideration only, supplies made in Canada excluding
    exports (Part V Schedule VI), financial services, and capital real property (`priorSuppliesInCanada`).
  - Short or long base years (`priorYearDays`, up to 371: 53 weeks, ITA s. 249.1(1)(a)) are annualized `× 365 /
    priorYearDays` for supplies/revenue/net tax (not simplified-method purchases, nor the goods test's two figures). Real property sold to a registrant (`realPropertySalesToRegistrants`,
    s. 221(2)(b)) is excluded from tax collectible and quick-method B but remains in real-property supply counts. Basic
    groceries (`basicGrocerySales`) count in thresholds but are not specified supplies (s. 15(1)(b)).
- **The goods test's threshold period (Regs. s. 15(3))**: `costOfPropertyForSale` and `basicThresholdSupplies` are the
  threshold period's: last fiscal year for an election in effect at the year's start ((b)); under (a) the four fiscal
  quarters the registrant relies on, either that qualifies ("any period"). The engine can't check which, and takes the
  period as given. The cost is refused without `basicThresholdSupplies`: `priorRevenue` (s. 2(3)(a)) counts supplies
  made outside Canada, basic groceries and s. 177(1.2)'s, and may be of another period, and this year isn't a threshold
  period.
- **Quick method's 40% goods test (Regs. s. 15(1), (5)(a))**: the goods rate where `costOfPropertyForSale` is at least
  40% of `basicThresholdSupplies`, both as given, nothing annualized and no rounding: the cost (`(A + B + C) × (365 /
  D)`) and the basic threshold amount (`(A + B) × (365 / C)`) are annualized over the same threshold period's days, so
  the factors cancel, whatever `priorYearDays` says. Exactly 40% takes the goods rate ("at least").
- **Quick method 1% credit day and new/prior elections**: The 1% credit (s. 17(1) D(a)) requires the election to be in
  effect on the first day of the fiscal year (since mid-year registration is out of scope); elections starting later in
  the year get nil. A new election at year start may choose the lesser of the two 4-quarter periods ending in the prior
  two quarters (s. 15(3)(a)); a new registrant with under 365 days of activity elects on expected supplies (s. 18, prior
  year omitted).
- **In-year termination and passenger vehicles**: Simplified method ends after Q2 or Q3 if prior-quarter supplies exceed
  $1M (s. 21.2(2)(a)), or the day before cumulative tax-included purchases pass $4M (s. 21.2(2)(c)); if already elected
  (`simplifiedMethodElected`), a prior-year threshold over $1M ends it after Q1 (s. 21.2(2)(b)). Passenger vehicle ITCs
  are capped at the acquisition-year capital cost limit under Reg. 7307(1)(b)/(1.1) (`tax/passenger-vehicles.json`;
  zero-emission vehicles 2019-2033, GST era from 1991; ETA s. 201, Regs. s. 21.3(4)). An annual filer's period is cut
  short before Q2 or Q3 if prior-quarter Canadian supplies pass $1.5M (s. 248(2)(b), (3)), or before Q4 if Q1-Q3 pass
  $6M (s. 245(2)(b)(i) overrides annual status for non-charities/non-LFIs).
- **Small supplier test (ETA s. 148)**: Small supplier status ends at the earlier of the supply day pushing a single
  quarter over $30,000 (s. 148(2)) and the second month of the first quarter whose prior four quarters exceed $30,000
  (s. 148(1)); the engine reports the day status ends (`notSmallSupplierFrom`) and works out no registration deadline
  (s. 240(1), (2.1)(b)).
- **Due dates vs. RC4022**: "Within one month" (ss. 237(1), 238(1)(b)) and "within three months" (s. 238(1)(a)(iii))
  follow Interpretation Act s. 28 (same calendar day, or month-end if none): one month after June 30 is July 30 and
  after September 30 is October 30 (whereas RC4022's table prints July 31 and October 31). Federal holidays extend
  `paymentDate` past `dueDate` (docs/model/conventions.md, Dates and the calendar).
- **Quick method election windows and s. 16(2)(c)**: Elections and revocations (earliest 1 year after election, s.
  227(4.1)(a)) take effect on the first day of a reporting period; no period is split between methods (s. 17(1)). Under
  s. 16(2)(c), "the first fiscal quarter ... that includes a reporting period" is read as *contains*: for monthly or
  quarterly filers (or an annual filer cut short after Q1), the election ends after Q1 (at `priorQuickMethodRate`, s.
  15(6)); for an annual filer cut short after Q2 or Q3 (whose shortened period lies in no single quarter), it ends after
  Q3 or Q4 respectively.

## Conventions

- An undated single-quarter breach of the $30,000 small-supplier limit (`overThresholdOn` omitted) is placed on the
  first day where evenly spread supplies exceed $30,000.
- In the request the HST page's fill from the plan makes (`HstRequests.pageRequest`; the projection's own HST doesn't
  read them), small-supplier calendar quarters start four quarters before last year using monthly accrued business
  income, and associates are treated as associated throughout all quarters given.
- Amounts not given by quarter/month are spread evenly (and quarter purchases over a quarter of a 365-day year);
  sub-categories (real property, capital assets, registrant sales) and ITCs are prorated in proportion to sales or
  purchases; omitted quarterly associate supplies spread last year's evenly.
- Omitted prior-year figures fall back to this year's (purchases with provincial HST added).
- `quick.forgoneInputTaxCredits` (planner figure, not on GST34) is the sum of running-cost ITCs at the cent for a full
  year, or their prorated share rounded once for a partial year.
- Fiscal months and quarters (ETA s. 243(3)) are calendar-month spans from the fiscal year's first day (3 months per
  quarter).
- The associates' amounts (`associatedSupplies`, its parts, `associatedSuppliesInCanada`, `associatedTax`) are each
  associate's as its formula gives it, annualized by its own fiscal year's days where that wasn't 365 (Regs. ss.
  2(3)(b), 21.1(1)(b); ETA s. 249(1)(b)): the request gives their total, and the engine adds it as given.
- `electionThresholdPeriods` use the request's current associate figures (prior-year associate history is not stored);
  if omitted, an existing election is assumed valid at year start. Unspecified quarters in `priorQuarterRevenue` are
  taken as nil.

## Rounding

- Standard form-line precision: docs/model/conventions.md, A form's precision.
- GST34 line 101 is rounded to the nearest whole dollar, half up (RC4022/RC4058), and quick-method line 103 Step 1
  multiplies line 101 as written. All other GST34 lines (103-115) are at the cent, half up, with line 109 as their sum;
  the quick method's 1% credit (line 107) and threshold amounts read revenue at the cent (not rounded line 101).
- Unrounded working figures (`WorkingMoney`) are kept for fiscal-month shares, partial-year method splits, simplified
  ITCs, annualized thresholds (`× 365 / C`), and instalment bases until written to a return line or threshold test.
- When `months` are given, each reporting period's return rounds its own lines independently and the year's lines are
  the sums of those period returns. Instalments are a quarter of the instalment base rounded to the cent.

## Indexing and years

- No HST thresholds ($30k, $400k, $1M, $4M, $1.5M, $6M, $3k) or rates are indexed (`tax/hst/reporting.json`,
  `tax/hst/on.json`, undated). Passenger vehicle limits (`tax/passenger-vehicles.json`, Reg. 7307) are keyed by
  acquisition year. The fiscal year's first day dates reporting periods and federal holidays.

## In the projection

- `HstMethod` (`planning.business`) and `CorporateHst` book `quick.keptAfterForgoneCredits` (`CorporateFlow.HstKept`)
  for quick-method corporations; the regular method keeps none and no remittances are booked.
- `BusinessHstRequests` (`planning.business`, the one seam that builds an `HstRequest`, for any owner, on the fiscal
  years `HstRequests` gives it from the corporation's year ends) builds each fiscal year's request from full-year sales
  and taxable running costs (independent of plan `startDate`, so the 1% credit on $30,000 is never prorated, s. 17(1)
  D(c); pre-start kept HST goes on the return via `BusinessAccruals.beforeStart` with no cash movement), allocated
  across calendar months by accrued business income (`BusinessAccruals.fiscalYearIncomeToMonthEnds`).
- On the quick method, `HstRequests.withAssociates` includes last year's sales and HST of corporations associated at
  last year-end (`associatedAtYearEnd`, Regs. s. 2(3)(b)) whose businesses charge HST.
- `HstMethod.Quick` carries `inEffectNextYear` and `fiscalYearRevenue` forward year to year. In the plan's first year,
  the year-before-last's revenue (365-day year) is passed in `electionThresholdPeriods`. If an election is not in effect
  (`quick.eligible` false) while the plan stays on the quick method, a new election is attempted on the fiscal year's
  first day using `priorQuarterRevenue` (s. 15(3)(a)); if still ineligible, the regular method applies. Businesses
  starting within the prior year are not tested on four prior quarters.

## Verification

- Meets docs/model/README.md, How each calculator is verified (`coverage + PIT`, outside-in audited, caller-wired).
- RC4022's and RC4058's published examples (`src/test/resources/published/hst/`, `HstPublishedExamplesTest`); whole
  cases worked by hand from the law before the engine ran, each asserting the figures its working gives (the worked
  examples: `HstWorkedExamplesTest` for the due days and the quick method's election and goods rate,
  `HstReportingWorkedExamplesTest`, `HstQuickMethodWorkedExamplesTest`, `HstSimplifiedWorkedExamplesTest`), and rules
  each at a case of its own (`HstCalculatorTest`); each method's GST34 lines adding up on the wire-contract scenarios
  (`HstFormLinesTest`); the request's constraints (`HstValidationTest`, where validator refusals are tested while the
  endpoint keeps a representative `invalid-*` scenario for the 400 response's shape) and what the calculator is built
  from (`HstRulesAndTablesTest`). Together they cover 96.5% of branches across the calculation and validation classes
  (enforced by `tools/check.sh`) and kill 99% of PIT's mutations (none uncovered), which let the `HstModel` differential
  specification be retired.
- Mutants left standing, each equivalent: a constraint's `return report(...)` replaced by `false` (what `report`
  returns); `SmallSupplierStatus.quarter`'s month arithmetic on a quarter's first month (1, 4, 7 or 10, where the
  mutation gives the same quarter); and `SimplifiedMethod.lastDay`'s boundary, purchases with 13% tax exactly at
  $4,000,000, which no amount in cents reaches.
- Published-example caveats: RC4022's instalment due-date table uses July 31 / October 31 vs. the statutory July 30 /
  October 30 (`sourceMethod`); RC4058's ABC Shoe Store (Alberta) and Al and Bob's Lumber Yard (Ontario/Manitoba) are
  pending multi-province support (docs/designs/other-provinces.md).
