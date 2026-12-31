# Guaranteed Income Supplement and the Allowance

## Scope

- A month or year before the first stored table (2026, with its July-December 2025 `earlierQuarters`) is refused, on
  `month` or `year` (docs/model/conventions.md, Published and projected years).
- Not covered: docs/model/README.md, Scope (another province's top-up, any social security agreement other than the
  Canada-US one, and GIS/GAINS rules a plan never meets such as separation directions, incarceration, a sponsor's
  undertaking, ministerial reconsideration/error remedies, fraud, and taxation/probate of a reassessment payment to an
  estate).

## Sources

- Old Age Security Act ss. 2, 2.1, 7, 8(3), 9, 11-23, 26, 37; Old Age Security Regulations ss. 5-9, 12-14, 27;
  Canada-United States social security agreement; Income Tax Act ss. 3, 56(1)(a), (t), 60(n), (w), 110(1)(f), 180.2;
  Interpretation Act ss. 28, 30; Ontario Guaranteed Annual Income Act (GAIA) ss. 1, 1.1, 2-8; R.R.O. 1990, Reg. 874 ss.
  1, 10 (stored in `src/test/resources/law/`). Benefits are the Acts' figures (`@Statute`).
- ESDC applications ISP-3550 (GIS) and ISP-3008 (Allowance / Allowance for the Survivor), CRA T4A(OAS) and lines
  11300/14600/23200 guidance (stored in `src/test/resources/forms/`).
- Reference data: `reference/oas/2026.json` (ESDC quarterly tables and Canada CPI v41690973) and
  `reference/benefits/gis-supplement/` (Ontario GAINS tables and Ontario CPI v41691919).

## How it works

### Eligibility from facts

- Evaluates eligibility month by month from `personalInformation`, `spouseInformation`, and `deceasedSpouse` (birth,
  death, OAS start/suspensions, residence history at 65, periods abroad, Allowance approval/application date, survivor
  remarriage). Each month pays GIS if OAS and GIS are payable (s. 11(7)(b)-(d)); else the Allowance if the spouse is
  alive, receiving OAS with GIS payable (s. 19(5), (6)(b)), and the applicant qualifies; else Allowance for the Survivor
  from the month after the spouse's death (s. 21(6)); nothing after the applicant's death.
- After the month of a spouse's death, a pensioner moves to the single rate on own income (s. 15(7.1)), while a spouse's
  Allowance runs through the death month (s. 19(5)). GAINS requires actual residence in Ontario at the month's start
  (GAIA s. 2(1)(b)). When facts are provided, `countedIncome` and `employmentExemption` reflect the couple while the
  spouse is alive in the asked month, else the applicant alone. Without facts, the request's explicit `applicant`,
  `spouse`, `spousePensionFrom`, and `spouseBenefitInPeriod` govern.

### Guaranteed Income Supplement

- Paid July to June on the prior calendar year's s. 2 income: net income excluding OAS, GIS, Allowance (c)(i), and CPP
  death benefit (c)(ii), less 3× unused federal dividend tax credit (d), less employee EI/CPP on employment income
  (a)(ii)-(iii) (including enhanced CPP as written, though net income already deducted it), less the employment
  exemption (b.1). Monthly income steps down by `$2` (single) or `$4` (couple), reducing GIS in `$1` steps.
- Maximum is `(A - B) × C` (s. 12(5)): `A` is the full monthly OAS (without s. 7.1 deferral, with 75+ increase, s. 2.1),
  `B` is the pensioner's un-deferred partial pension (so deferral does not reduce GIS, while a partial pension increases
  it), and `C` is the special qualifying factor (1, or years/10 under an agreement with <10 years after 18).
- Non-taxable, but included on T1 line 14600 and deducted at line 25000, so net-income tests (GST/HST credit, OTB, CCB)
  and the OAS recovery tax (ITA s. 180.2(2) A(a)) see it. Recovery exceeding OAS pension reduces line 25000 (CRA 5000-D1
  chart; the personal tax return's `T1TaxableIncome` does it). The projection reports the part past the OAS pension as
  its `supplementsRecovery` (docs/model/gis.md, In the projection).

### The Allowance and Allowance for the Survivor

- For ages 60-64 (month after 60th birthday through 65th birthday month) without OAS, requiring 10 years of Canadian
  residence after 18 prior to approval (ss. 19(1)(c), 21(1)(b); counted back from 65 excluding non-residence periods)
  and residence in Canada the day before approval if under 20 years. Suspended after 6 consecutive months outside Canada
  (ss. 19(6)(c), 21(9)(b); GIS suspended likewise under s. 11(7)(c)).
- While a spouse receives the Allowance, the pensioner's GIS uses the couple-OAS rate less 16× OAS maximum (s. 22(2)),
  or Part II's single-pensioner rate less the Allowance under s. 22(6) where joint income causes a shortfall (tested at
  nil joint income so a special-qualifying-factor shortfall does not trigger s. 22(6)). When income or suspension zeroes
  the Allowance, the pensioner receives Part II's supplement (s. 22(5)).
- Payment begins the month after `allowanceApproved` (s. 23(1); derived from `allowanceApplicationReceived` under Regs.
  s. 12(1)-(3) if omitted, capped at 1 year retroactive). A couple's joint application covering the death period or next
  carries over to Allowance for the Survivor without re-application (s. 21(5)). Positive Allowances at or under `$2` pay
  `$2` (Regs. s. 6).

### Top-up rules

- Under s. 12.1(1)-(2), when a pensioner's spouse has no OAS in the month: if the spouse will receive OAS in a later
  month of the same quarter, s. 12.1(2) pays the couple top-up; otherwise s. 12.1(1) C applies only if the pensioner has
  no spouse or a spouse to whom *no benefit* (OAS, GIS, Allowance, or Allowance for the Survivor) may be paid for *any*
  month of the payment period. If the spouse receives any benefit in another month of the period (including after the
  pensioner's death, or an Allowance that starts/stops mid-period), C has no words and no top-up is paid (kept as
  written).

### Ontario GAINS

- Paid with GIS to Ontario residents (GAIA s. 2(4), s. 3(1.1)(b)): monthly maximum less `$0.50` per full `$24` of own
  income, `$48` of couple's income, or (with a spouse entitled to no GAINS, OAS pension, or GIS, or on Allowance) `$48`
  of couple's income over `12 × recipient's maximum single OAS` (75+ rate from 75). If the spouse receives OAS without
  GAINS (`spouseReceivesProvincialSupplement` false), neither s. 2(4)(b) nor (c) applies and GAINS is nil. Positive
  amounts under `$2.50` pay `$2.50` (s. 5(4)). Stops immediately for any month starting on or after ceasing Canadian
  residence (s. 2(1)(b)).

### Statements of estimated income

- **Federal (OAS Act s. 14, s. 26(1))**: Optional filing (`estimatedIncome`, `spouseEstimatedIncome`) for the asked
  month's payment period (July Y to June Y+1) upon employment/business cessation or pension loss/reduction (Regs. s. 13
  event month): s. 14(2)-(4) for events in the period (effective the month after a cessation's month, s. 14(7)(a), and
  from a loss's own month, s. 14(7)(b); a December cessation's is s. 14(3)'s, the next year, all of its pension income),
  s. 14(5)-(6) for events in Y-1 or Jan-Jun Y (effective July Y). Estimate = annualized post-event pension income (Regs.
  s. 14) + other employment and business income net of EI/CPP + base-year income without employment/business/pension
  income.
- **Ontario GAINS (GAIA s. 6(2)-(5))**: Separate optional filing (`provincialEstimatedIncome`,
  `spouseProvincialEstimatedIncome`) for the fiscal year: s. 6(2)-(3) in-period, s. 6(4)(a)/(5)(a) base calendar year,
  s. 6(4)(b)/(5)(b) April-June prior fiscal year (Jan-Mar events have no Ontario statement).

## Readings

- **OAS s. 14 statements**: Apply to one payment period (s. 14(1)), with deadlines running past the period (end of
  second/next payment period) and retroactivity from the application, not the statement (s. 11(7)(a)). Multiple events
  in a period are permitted; the later supersedes from its s. 14(7) month. Under s. 18, only the base-year component can
  reconcile (reconciling to the full estimated year would undo the exclusion of pre-event earnings).
- **GAINS s. 6 statements**: "Defined income" (GAIA s. 1(1)) includes OAS, GIS, Allowance, GAINS itself, and CPP
  benefits (except death benefit), so s. 6(2)(b)/(3)(b)/(4)(b)(ii)/(5)(b)(ii) annualize those benefits alongside private
  pensions — often pushing the estimate above GAINS's reach (kept as written). Where the statement's own GAINS falls in
  its annualized part, the amount is solved as a fixed point. A December cessation falls under s. 6(2) with nil
  post-month part. Pension loss (s. 6(3), (5)) requires *private* pension income (Reg. 874 s. 1(1)), excluding CPP
  retirement pensions (unlike federal Regs. s. 14). Event months follow OAS Regs. s. 13 via s. 7(2).
- **GAINS `$48` steps vs. Ontario rate tables**: GAIA s. 2(4)(c) counts each full `$48` of the excess over `12 × OAS`
  (October–December 2026: starting at `$9,198` / `$10,113`), whereas Ontario's published tables align steps to multiples
  of `$48` (`$9,216` / `$10,128`) and print amounts below `$2.50`. The engine follows the Act.
- **Reassessments and recoveries (OAS Act ss. 18, 26, 37; GAIA s. 8)**:
  - *Federal*: s. 18 adjusts only when the *applicant's* own base-year income moves (paying shortfalls under (b),
    recovering overpayments under (a), each direction separately). A *spouse's* income change alone triggers only s.
    37(1) overpayment recovery — nothing pays a shortfall caused solely by a spouse's lower income (kept as written).
  - *Ontario*: s. 8(1) compares actual vs. shown income for the applicant only (no s. 37 equivalent for spouse-only
    changes), waives shortfalls under `$5`, and requires recovery to begin by the end of the next fiscal year (s. 8(2);
    once begun, continues until recovered under s. 8(2)(b)).
  - *Income tax on recoveries*: Benefits withheld to recover an earlier overpayment remain "received ... in satisfaction
    of" the debt (ITA s. 56(1)(a)) and are included gross on T1 lines 11300/14600 (no s. 60(n) deduction because s.
    110(1)(f) deducted the supplement). Although CRA's T4A(OAS) box 21 nets recoveries, the Act governs: an overpaid
    supplement enters net income (line 23600) both when paid and when recovered, washed out of taxable income by s.
    110(1)(f) both times.
- **Pension income in s. 14 (Regs. s. 14)**: Includes CPP benefits (except death benefit, (e)) and U.S. social security
  benefits (superannuation or pension payments under a law other than the OAS Act's or a province's, (f)), but excludes
  RRIF/LIF payments (ITA s. 56(1)(t), not s. 56(1)(a)(i)). So a U.S. benefit's end or cut is a loss of pension income
  (Regs. s. 13(b)), and a statement's base-year part (s. 14(2)(c) and the others' (c)) is the return without it. The
  income the GIS reads otherwise (OAS Act s. 2 "income", the year's income computed under the Income Tax Act) holds the
  benefit whole: the treaty's 15% and s. 110(1)(h)'s 35% are deducted from net income in computing taxable income, after
  it.
- **U.S. social security benefits for GAINS**: private pension income (Reg. 874 s. 1(1) "private pension income" (f),
  pension payments other than the OAS's, the CPP's or GAINS's), so defined income (GAIA s. 1(1)): left out of a
  statement's year as though with no defined income, counted in its (b) or (ii) part, and its fall a loss under s. 6(3),
  (5).

## Conventions

- **Recovery set-offs (where s. 18(a) / GAIA s. 8(1)(a) are silent)**: Whole subsequent payments are withheld until
  recovered, federal out of GIS/Allowance first then OAS pension, provincial out of GAINS only (oldest provincial
  recovery first when multiple are outstanding).
- **Presentation**: s. 22(6) deducts Allowance from GIS base before top-up; Regs. s. 6's `$2` floor is made up on the
  Allowance base.
- **Standalone request defaults**: Omitted month defaults to January (or current month if year omitted); omitted
  `otherBaseYear` reuses the asked month's base-year income; omitted residence at 65 defaults to 40 years; omitted
  Allowance approval/application assumes timely application upon entitlement with automatic annual renewal (including s.
  21(5) survivor renewal); fixed `oasPension`/`spouse` fields hold for the year unless facts are given.
- **Income input modes**: Accepts either pre-computed s. 2 income or `baseYearReturn` / `spouseBaseYearReturn` (from
  which the calculator computes s. 2 income and s. 14(2)(c)).
- **Projection conventions**: Pay covers forward to the day before the next pay (Reg. 13(a)(i)); late-filed statements
  are filed only if no earlier month's benefit is reduced; each spouse chooses statements independently; for a GAINS
  fixed-point oscillation between two `$0.50` steps, the lower increment is filed; unrun-year provincial estimates use
  the last completed year's return as a stand-in; s. 8 / s. 18 adjustments settle starting in January (or to the estate
  at death, probated with the estate for shortfalls; federal recovery debt paid from cash flow/estate under s. 37(2)).

## Rounding

- Standard rules: docs/model/conventions.md, A form's precision.
- Statutory income steps: GIS base monthly income floored to `$2`; top-up C and Allowance monthly joint/residual incomes
  floored to `$4` (a survivor's residual income to `$2`); special-qualifying-factor products rounded up to `$4`; pension
  equivalent rounded up to `$3` (ss. 12(5), 12.1, 22(1)-(4)). The Act's "rounded supplement equivalent" (up to `$1`, s.
  22(1)) is used by no formula, and the engine takes the supplement equivalent unrounded. GAINS steps down by `$0.50`
  per full `$24` / `$48` (s. 2(4)).
- Working figures (`WorkingMoney`) stay unrounded for the employment exemption, counted incomes, annualized statement
  parts, and Allowance before s. 22(6) subtraction; each paid benefit is rounded to the cent, half up (so s. 22(6) GIS +
  Allowance can differ from Part II GIS by 1 cent). Minimums (`$2` Allowance, `$2.50` GAINS) apply after rounding.

## Indexing and years

- Pre-first-stored-year refusal and quarterly CPI chain: docs/model/conventions.md and docs/model/oas.md, Indexing and
  years.
- GIS base, top-up A, and survivor supplement equivalent index quarterly from the prior quarter's **rounded** amounts
  (OAS Act ss. 12(2), 12.1(3), 22(4.2), 22.1(4); Regs. s. 8). `reference/oas/2026.json` stores 2026 quarters and July
  2025-September 2026 `earlierQuarters` (base/top-up split derived from GAINS tables and ESDC totals).
- GAINS maximum indexes each July from the last adjusted **rounded** maximum (GAIA s. 1.1(3)-(6)), multiplied by `1 +
  Ontario CPI change` (to 3 decimals, 12 months to prior September 30, `on-consumer-price-index.json`), rounded **up**
  to the dollar when positive and above the last adjusted index (July 2027's `$94` rests on published CPI alone).

## In the projection

- `GisSchedule` / `GisRequests` builds monthly requests from plan facts and `BaseYearIncomes` (`opening.yearBefore` and
  `opening.twoYearsBefore` seed pre-plan base years at plan start so benefits can run from the plan's first year; where
  omitted, benefits start the July after the plan's first year).
- `EstimatedIncomes` / `GisStatements` evaluates optional federal (s. 14) and Ontario (GAIA s. 6) statements at the
  first half of each payment period (July-December), with late-filing in January-June (paying arrears) and support for a
  second event within the period. Base-year returns without employment/pension income are recomputed via `TaxAtYearEnd`.
- `ProvincialGisAdjustment` reconciles unrun-year Ontario s. 6 estimates at year-end against actual returns/benefits
  (GAIA s. 8); `GisSchedule.overpaid` reconciles July-December payments after a base-year superficial-loss rework (OAS
  ss. 18, 26, 37; GAIA s. 8). Recoveries are tracked in `GisAdjustments` and booked via `HouseholdFlow.BenefitSetOff`
  while keeping benefit income gross.
- `supplementsRecovery` is the projection's (`planning.projection.GovernmentPensions`), not a calculator's field: the
  recovery tax past the OAS pension (its `oas.recovery` is the part up to it), taken from the GIS and the Allowance
  together, as T1 line 14600 holds both and neither the Act nor CRA splits it between them.

## Verification

- Verified per docs/model/README.md, How each calculator is verified, against ESDC October-December 2026 Tables 1-5,
  ESDC quarterly reports, and 2026 Ontario GAINS tables (`src/test/resources/published/gis/`, using `sourceRounds` where
  published tables print GAINS under `$2.50` or Allowances under `$2`), its suite without Spring (`OasTestUtils`): the
  unit and validation tests (`GisRulesAndValidationTest`, including all validator refusals,
  `OntarioStatementOfEstimatedIncomeTest`), the form lines (`BenefitFormLinesTest`, over the endpoint's wire-contract
  scenarios), and whole cases worked by hand before the engine ran (`GisWorkedExamplesTest`: the income, a statement of
  estimated income, the eligibility the facts give, the Allowances and Ontario's top-up), passing JaCoCo branch coverage
  (at least 95% on calculation and validation classes, enforced by `tools/check.sh`) and PIT mutation testing. The
  endpoint keeps its wire-contract snapshots and one `invalid-*` scenario (`invalid-year-before-first-stored-table`) for
  the 400 error-response wire shape.
