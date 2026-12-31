# Old Age Security

## Scope

- Not covered: docs/model/README.md, Scope (any social security agreement other than the Canada-United States agreement,
  third-state totalization, deferral incarceration under s. 7.1(4)(c), and non-resident Part XIII / s. 180.2(4) tax).
- A pension first paid before July 2025 (the first stored OAS quarter) is worked from the Act's terms, with the response
  showing July 2025 onward (docs/model/conventions.md, Published and projected years): the first full year is 2026,
  schedules begin at July 2025, and break-even against 65 counts payments from July 2025 onward.

## Sources

- Old Age Security Act, Old Age Security Regulations, Income Tax Act s. 180.2 (Part I.2 recovery tax), and the
  Canada-United States social security agreement (SI/82-105, SI/84-146, SI/97-111) (stored in
  `src/test/resources/law/`).
- T4A(OAS) slip (CRA, stored in `src/test/resources/forms/`): box 18 (taxable pension), box 21 (net supplements). The
  pension itself is the Act's figure (`@Statute`).
- Reference data: `reference/oas/<year>.json` (published quarterly amounts and Statistics Canada CPI months) and
  `reference/oas/agreements.json`.

## How it works

- **Entitlement, deferral, and 75+ increase**: OAS is paid from the month after approval (s. 8(1)) through the month of
  death, inclusive (s. 8(3)). A start is approved on the day of the month the person was born in the month before first
  payment (or the shorter month's last day, e.g. February 28 for February 29; docs/model/conventions.md, Dates and the
  calendar). No month before July 2013 earns the deferral increase (s. 7.1(4)(a)). A partial pension started late pays
  the greatest of s. 7.1(3)'s three options: the partial pension first qualified for (s. 3(2), on years of residence
  then, s. 7.1(2)) increased from the month after qualification; while living in Canada, the full pension increased from
  the month after reaching 40 years; or the residence at start without deferral. From age 75, the pension increases by
  10% (s. 7.1(5), (6)).
- **Residence and periods abroad**: Residence is counted in whole months (`residencyYears` and `residencyMonths` at 65,
  plus each whole month lived in Canada after 65 under Interpretation Act s. 28(c)); the 10-, 20-, and 40-year tests
  read this aggregate, and the partial pension counts its whole years (s. 3(4)). `periodsAbroad` is an ordered,
  non-overlapping list of periods outside Canada, each `CEASED_TO_RESIDE` (s. 9(3)) or `ABSENT` (s. 9(1)), at any age.
  Non-residence pauses post-65 residence accrual until return; pre-65 periods are already excluded from the given
  residence at 65 but are still read for s. 3(1)(b)(iii)'s 10-year test and s. 3(2)(b)'s day before approval. With fewer
  than 20 years of residence, a partial pension requires residence in Canada the day before approval (s. 3(2)(b)), is
  suspended from six months after the month of ceasing to reside until the month of return (s. 9(3), (4)), and is
  suspended for an absence from the seventh month after the later of the month left and the month of approval until
  return (s. 9(1), (2)). Months that would be suspended if the person were a pensioner from qualification do not earn
  deferral increases (s. 7.1(4)(c)).
- **1977 full-pension grandfathering**: A full pension is 40 years of residence (s. 3(1)(c)), or s. 3(1)(a)/(b) without
  40 years (`statusOnJuly1977`: pensioner on July 1, 1977, or then 25 and resident in Canada, having resided after 18,
  or holding a valid immigration visa) with 10 years of residence before approval, or the year before approval plus
  pre-10-year adult presence at least three times the absences in those 10 years (s. 3(1)(b)(iii)), increased from the
  month after first qualifying. Those 10 years read `residentInCanadaSince` (or, if omitted, place the given residence
  at 65 backward over non-abroad stretches) and `presenceBeforeResidenceMonths`; non-resident days and temporary
  absences exceeding one year count as absent (temporary absences not exceeding one year do not interrupt residence or
  presence, OAS Regulations s. 21(4)(a)).
- **Canada-United States social security agreement**: Under OAS Act s. 40(1)(d) and `reference/oas/agreements.json`, US
  credits (`agreementPeriods`, in whole calendar quarters of 3 months, Art. VIII(2)(a)) after age 18 and not overlapping
  post-65 Canadian residence totalize toward the 10- and 20-year tests once the agreement is in force, provided Canadian
  residence from January 1, 1952 is at least one year (Art. VIII(1)(b)(ii)). Only Canadian residence from January 1,
  1952 (`residencyMonthsBefore1952` excluded) and US credits from that date count for agreement totals, and a pension
  entitled or paid abroad solely through totalizing is computed as a partial pension on post-1951 Canadian residence
  alone (Art. IX(1), (2)), switching for the seventh month abroad and back on return. A start approved before the
  agreement's first proclamation (February 9, 1982, SI/82-105 Art. XVI(4)) does not totalize; starts after it apply the
  version in force at approval and, from October 1, 1997 (SI/97-111 Art. 8(3)), the higher of the versions (SI/84-146
  pays abroad on totalized 20 years only in the United States, Art. VIII(2); SI/97-111 pays anywhere).
- **Recovery tax and GIS/Allowance link**: The OAS recovery tax (ITA s. 180.2) reduces net income on the return. GIS
  stops with OAS suspension (s. 11(7)(b)) and for any month beginning six or more months after leaving Canada (s.
  11(7)(d)); the spouse's Allowance stops with the pensioner's GIS (s. 19(6)(b)).

## Readings

- **Deferred full pension rounding and zero-inflation oddity**: OAS Regulations s. 8(2) rounds a deferred full pension
  once from the quarter's unrounded product ("the product obtained under subparagraph (1)(a)(i), as increased under
  subsection 7.1(1)", e.g. October 2026's `$751.97 × 1.014 = $762.49758`), before the 10% at 75 is added and rounded
  again (s. 7.1(5), (6)). A partial pension is rounded from the month's full pension (s. 3(3), Regs. s. 7), and without
  deferral is s. 3(3)'s share of the s. 7(5) full pension. In a quarter with no CPI adjustment, the product is the
  quarter before's rounded amount itself, so a deferred pension in pay can drop by 1 cent (e.g. start at 66 in June 2027
  at 0% inflation: `$764.03 × 1.001 × 1.072 = $819.86`, then July `$764.79 × 1.072 = $819.85`). Kept as written.
- **Recovery tax base vs. T1 chart**: ITA s. 180.2(1)'s adjusted income is income without the s. 20(1)(ww) and s. 60(w)
  deductions, so split income (TOSI) remains in the recovery tax base even though CRA's 5000-D1 chart for line 23500
  starts from line 23400 (after the split-income deduction). The Act is followed.
- **s. 3(1)(b)(iii) 10-year test**: "Resided in Canada for the ten years", presence ("an aggregate period"), and
  "aggregate periods of absence" are counted in days. When `residentInCanadaSince` is omitted, the residence months at
  65 are placed back from 65 (or from ceasing to reside if not back by 65) over stretches resided in (latest first,
  using Interpretation Act s. 28(c) whole months), so every day from that start to 65 except non-residence periods
  counts as residence, odd days of later stretches included.
- **SI/82-105 text**: The 1982 agreement's Chapter 2 is read from the consolidated text (SI/84-146); the pre-1984
  unconsolidated text is not on Justice Laws.

## Conventions

- In the standalone OAS estimate, other net income (given in reference-quarter dollars) is indexed to each year by the
  average of that year's quarterly prices, which can fall as well as rise (no statute indexes it; the pension's own
  floor, s. 7(3)-(4), does not apply to it), and rounded to the cent, half up (as T1 line 23400), before adding OAS for
  the recovery tax.

## Rounding

- Standard rules: docs/model/conventions.md, A form's precision. T4A(OAS) amounts are paid amounts and stay at the cent.
- Monthly pensions are rounded to the cent, half up: deferred pension rounded first (Regs. s. 7, 8(2)), then the 10%
  from age 75 added and rounded again (s. 7.1(5), (6)). Working figures (the quarter's unrounded product, partial
  shares, deferral increase) stay unrounded (`WorkingMoney`) until each statutory rounding point.

## Indexing and years

- Pre-first-stored-year rule and standard indexing: docs/model/conventions.md, Published and projected years.
- Each payment uses its month's quarter, never below the prior quarter (s. 7(3), (4)). Quarters before the published
  quarter in the reference year use their published amounts (`earlierQuarters`). After the published quarter, each
  quarter is the prior quarter's **rounded** amount (s. 7(2)(a); Regs. s. 8(1)(a)(i)) × the CPI ratio to three decimals,
  rounded to the cent: the 3-month average CPI ending two months before the quarter (rounded to one decimal, Regs. s.
  9(2)) over the highest such prior index (s. 7(4)(b)). GIS and the Allowances follow the same chain.
- Published Statistics Canada CPI months are stored in `reference/oas/<year>.json` (`consumerPriceIndex`, to September
  2026), so near-term quarters follow known CPI even at 0% plan inflation; later months grow from the last stored month
  by `prices`, to one decimal. At a constant plan inflation rate, every quarter's 3-decimal ratio rounds the same way,
  causing slight drift from the annual rate (e.g. at 2.5%, 1.006 vs. 1.00619 gives ~2.42%/yr; at 2%, 1.005 vs. 1.00496
  runs slightly fast).
- The recovery tax threshold (ITA s. 180.2) comes from the personal tax tables (docs/model/personal-tax.md).

## In the projection

- The projection requests each person's OAS once as a `ONE_START` estimate from plan start to death
  (`OasRequests.oasPension`; `GovernmentPensionSchedule` reads its months). Monthly OAS recovery tax withholding (ITA s.
  180.2(3)–(4)) is deducted from each OAS pension payment using the base taxation year's adjusted income known by the
  end of the preceding year (`year - 2` for January–June, `year - 1` for July–December, including pre-plan
  `opening.yearBefore` and `opening.twoYearsBefore` when provided): each payment is deposited net while keeping gross
  OAS income on T1 line 11300 and crediting the withheld tax on line 43700, with final Part I.2 recovery tax reconciled
  on the return (ITA s. 180.2(2)).

## Verification

- Verified per docs/model/README.md, How each calculator is verified, against ESDC's published start-age amounts
  (`src/test/resources/published/oas-estimate/`, `OasPublishedExamplesTest`), the pure-JUnit suite without Spring
  (`OasTestUtils`: `OasCalculatorTest`, including all validator refusals, `OasRulesAndHelpersTest`,
  `DefaultOasRulesTest`, `OasResidenceAndEntitlementTest`, `QuarterlyPensionTest`, `BenefitFormLinesTest`), a whole case
  worked by hand before the engine ran (`OasEstimateWorkedExamplesTest`), passing JaCoCo branch coverage (at least 95%
  on calculation and validation classes, enforced by `tools/check.sh`) and PIT mutation testing (its former differential
  model retired). The endpoint keeps its wire-contract snapshots and one `invalid-*` scenario (`invalid-fields`) for the
  400 error-response wire shape. CRA's OAS recovery tax example is currently published only for 2025 (docs/roadmap.md,
  Annual upkeep).
