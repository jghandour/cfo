# Child benefits

## Scope

- A benefit year before the first stored table (July 2025) is refused, on `benefitYear` (docs/model/conventions.md,
  Published and projected years).
- Not covered: docs/model/README.md, Scope (another province's benefit, a parent or grandparent as a dependant,
  exclusions and immigration/citizenship tests the plan never reaches, and a move to another province or a second period
  abroad within a benefit year).

## Sources

- Income Tax Act ss. 122.5-122.62, 160.1, 257; Ontario Taxation Act, 2007 ss. 23, 104; Interpretation Act s. 30;
  Legislation Act, 2006 s. 90 (stored in `src/test/resources/law/`). The benefits themselves are the Acts' figures
  (`@Statute`).
- CRA forms RC66 (Canada Child Benefit Application) and RC65 (Marital Status Change) (stored in
  `src/test/resources/forms/`); Booklet T4114 (its examples are in `src/test/resources/published/child-benefits/`) and
  form CTB9 are not stored.
- Reference data: `reference/benefits/child/<year>/federal.json` and `on.json`.

## How it works

- **Eligibility and child ages**: Covers the Canada child benefit (CCB) with the child disability benefit (ITA s.
  122.61) and the Ontario child benefit (Taxation Act, 2007 s. 104), both non-taxable. A child counts while under 18 at
  the beginning of the month (s. 122.61(1) E) — from the month after birth to the month of the 18th birthday, at the
  under-6 rate through the month of the 6th birthday, unless born on the 1st (Interpretation Act s. 30 attains age at
  the start of the birthday). Ontario counts children on "the first day of the month" (s. 104(5) B), read at its first
  instant (Readings), so its months are the federal benefit's. Paid on CRA's dates to the eligible individual at the
  month's beginning (s. 122.61(1)); in the projection, a parent's death passes the child to the other parent from the
  following month (`ChildBenefitRequests`).
- **A child's death** (`died`): the month of death is an ordinary month (the child alive at its beginning counts; one
  born and dead in it doesn't). The six months after it (ITA s. 122.62(9)'s "died in any of the six preceding months")
  the child is deemed a qualified dependant while under 18 at their beginning had it lived ((9)(b)), at the rate for the
  age it would have had ((11)), with the child disability benefit it had ((12) carries the year of death's into the next
  for a death from July 1); the recipient is deemed its eligible individual where they were one immediately before the
  death ((10)(b): `eligibleImmediatelyBeforeDeath`, left out the `eligible` runs at the death's month's beginning, and
  resident in Canada on the day of death) and, for months that begin after August 31, 2025 ((10)(c), S.C. 2026, c. 3, s.
  44(2): `deathResidenceTestFrom` in the federal tables), resident in Canada at the deemed month's beginning; before
  then a recipient abroad is paid for the deemed child alone. No one is a shared-custody parent of a child who has died
  (Readings). Ontario applies (9) and (10) for a death after 2024 (s. 104(2.1)); the federal ones apply to deaths after
  2024 too (S.C. 2024, c. 17, s. 31(2)): each jurisdiction's tables give the last day before such a death
  (`deathsDeemedAfter`), and a death on or before it deems no month, the CPP link's months among them. The `children` of
  a month count the deemed child.
- **Base-year income and marital status changes**: Benefit years run July to June on the prior calendar year's adjusted
  income (recipient + cohabiting spouse at base year-end, without the s. 20(1)(ww) split-income deduction; same for
  Ontario, s. 104(1)). Post-base-year status changes (RC65 Step 3: union, separation, or spouse's death) take effect
  from the month after the event for months on the same base year (s. 122.62(5)-(8), Ontario s. 104(2)): after death or
  separation, only the recipient's net income (not adjusted) counts; after a union, the recipient's and new spouse's
  adjusted incomes count; the last change in a month governs. As written, a change lasts only until the next July (when
  the next base year's December 31 spouse governs again; CRA practice may differ, but the Act is followed), and a change
  taking effect before July does not alter the benefit year. RC65's divorced and single statuses are not taken (they do
  not change cohabiting status after separation).
- **Under-$20 lump sum and Ontario minimum**: When the first month with combined CCB + CDB under $20 is positive (more
  than half a cent), s. 122.61(2) pays all remaining months of the year as a lump sum in that month, valued on the facts
  at that month's end (the next month's beginning, including children in care then and status changes taking effect next
  month). A later month with a higher entitlement (e.g. a later birth or lower income) pays only the excess over the
  expected amount; a later month with less pays nothing, so the year can pay more than the sum of its monthly amounts.
  Ontario does not adopt s. 122.61(2) and stays monthly, paying nil if the July-to-June year totals less than $2.01 (s.
  104(6.2)).
- **Shared custody**: Under ITA s. 122.6 and s. 122.61(1.1) (Ontario s. 104(5.1)), if the recipient is a shared-custody
  parent of any child at a month's beginning (`sharedCustody` month runs, within `eligible` runs), each benefit is half
  the sum of the benefit with all children and the benefit with non-shared children alone (each floored at nil). Because
  a shared child affects the total child count in the reduction formulas (Q and O), its half is not separable from the
  other children's.
- **Residence**: A recipient not resident in Canada at a month's beginning (`leftCanada`, `returnedToCanada`) is not an
  eligible individual for that month and receives nothing federally or from Ontario (s. 122.6 "eligible individual" (c);
  Ontario s. 104(4) 1-2). Net income for a year lived abroad in whole or part is world income as if resident throughout
  (s. 122.61(3), form CTB9).
- **Reassessment**: When `refunded` (with `through`, a month in the benefit year) is provided, `overpaid` is what was
  paid through that month less what those months now entitle (ITA s. 160.1(1)(a), no interest under (1)(b); negative
  means a shortfall owed to the recipient). Ontario waives repayment if the 12-month repayable total is $2 or less (s.
  104(8)-(10), `repaymentThreshold`). The province's part of `refunded` is `@StatuteByJurisdiction` with the province's
  `repayable`, as `overpaid`'s is.

## Readings

- **Shared custody formula**: s. 122.61(1.1)'s A and B are the full `(A + M)/12` of s. 122.61(1); because `A` (`E - Q`)
  and `M` (`N - O`) are each floored at nil (s. 257) before summing, half their sum equals half of each benefit, and the
  response keeps CCB and CDB separate. In B ("without reference to ... subparagraph (b)(ii)"), the shared child is
  excluded from E, Q's child count, N, and O's child count.
- **Lump sum with shared custody, death, or departure**: s. 122.61(2) applies to the s. 122.61(1.1) halved amount and
  projects future months on shared custody and residence as at the lump-sum month's end (later departures, deaths, or
  custody changes are not foreseen; a child's death by then is, with its deemed months). Consequently: (1) a recipient
  who dies after a July lump sum keeps the full expected year while the surviving parent's first under-$20 month lumps
  the remaining months again; (2) a recipient who leaves Canada after a July lump sum keeps the lump sum and receives
  nil in the abroad months; and (3) a shared-custody parent whose half is under $20 (while the full amount is not) gets
  lumped and can receive more than half the full-time year if they later leave Canada. Oddities of the Act as written.
- **Ontario's first day**: s. 104(5) B counts the dependants of "the first day of the month", and s. 104(4) para. 2 asks
  residence in Ontario on it; both are read at the 1st's first instant, as the federal Act's "at the beginning of the
  month" (s. 1(6): "In any case of doubt" the Act is applied "consistent with similar provisions of the Federal Act"; a
  count needs one instant, where "at some time during the day" would let two parents count one child for one month). So
  a child born during the 1st counts from the next month, as federally; one dying on the 1st counts that month; one 18
  on the 1st doesn't; a recipient back in Ontario during the 1st isn't resident for that month. Settled by two
  independent readers to one; the reading not taken is any time during the day. s. 104(5.1) reads shared-custody status
  at the same instant.
- **A shared child after its death**: s. 122.62(10) deems each parent who was an eligible individual immediately before
  the death (a shared-custody parent is one, s. 122.6 (b)(ii)) its eligible individual; a "shared-custody parent" is one
  of two parents who "reside with the qualified dependant", which no one does with a child who has died, so s.
  122.61(1.1)'s half doesn't apply to it: each parent is paid the child's full amount for the deemed months, the two
  together double what they were paid while it lived. An oddity of the text, kept as written (AGENTS.md, The law);
  settled by two independent readers (fairly clear). The reading not taken keeps the half. Where a living sibling is
  still shared, (1.1) applies to the month with the dead child in both A and B (it is the parent's through (10), not
  (b)(ii)). Ontario's the same (s. 104(2.1), its own s. 104(1) "shared-custody parent").
- **The disability amount by taxation year**: s. 122.61(1) N (a) counts the children for whom an amount "may be deducted
  under section 118.3 for the taxation year that includes the month", and a benefit year reaches two taxation years:
  `disabilityTaxCreditYears` lists the years where they differ; `disabilityTaxCredit` keeps its meaning, every year (the
  two refused together). In a deemed month after a death, the year of death's, which s. 122.62(12) carries into the next
  year for a death from July 1. A year after the year of death is refused: no amount may be deducted under s. 118.3 for
  a year the child didn't live in (s. 118.3(2): a dependant "resident in Canada at any time in the year"), the next
  year's coming from (12) alone.
- **Immediately before the death**: (9)(c) and (10)(b) ask the status at the death, which the month-beginning runs can't
  give when it changed between the 1st and the death: `eligibleImmediatelyBeforeDeath` gives (10)(b)'s, its residence in
  Canada read from `leftCanada` and `returnedToCanada` on the day of death (at its first instant, as the request's days
  are read): given `true` beside a recipient abroad on the day, the residence decides, as the field gives (a) and (b) of
  "eligible individual" alone and the request's days its (c). Left out, the runs at the death's month's beginning (a
  convention: the status the request already gives for that month), filled in by the normalizer. (9)(c)'s qualified
  dependant is the child's own status (alive and under 18 at the death), which the birth and death dates give.
- **Status-change effective month**: s. 122.62(5)(a)-(7)(a)'s "first calendar month that begins after that event" is the
  following month even when the event occurs on the 1st. A separation is dated its first day apart once it has lasted 90
  days due to a breakdown (s. 122.6; RC65).
- **Union after separation on the same base year**: A union under s. 122.62(7) ends a prior separation's deeming under
  (6) from (7)'s effective month (both cannot govern the same month, and continuing (6) would nullify (7)(b)); the
  recipient's and new spouse's adjusted incomes are added from then.
- **Residence boundary**: s. 122.6 "eligible individual" (c) is tested at the first instant of the month: leaving on the
  1st is still resident for that month; returning on the 1st is not yet resident.
- **Prison and non-resident spouse**: Neither ss. 122.6-122.62 nor Ontario s. 104 excludes an incarcerated person
  (unlike s. 122.5(2)(b)), and a spouse's incarceration is not a breakdown separation (RC66 Step 3). A non-resident
  spouse affects only their income under s. 122.61(3) (already the input) and the out-of-scope (c) exception.

## Conventions

- Running-total cent rounding so monthly payments sum to the year: docs/model/conventions.md, Splitting an amount at the
  cent.
- **API**: Shared-custody and eligibility runs extending outside the benefit year are accepted and clipped to the year's
  months.
- **Projection shared custody**: During a child's `sharedCustody` months, each living parent in the plan is a
  shared-custody parent paid on their own family income (a parent outside the plan is not modelled). Outside those
  months, the first living parent is the sole recipient. Shared custody ends on a parent's death (s. 122.6: one of two
  parents) unless the other parent is outside the plan.
- **Projection residence**: A recipient who ceases to reside in Canada (OAS `CEASED_TO_RESIDE` period) is assumed to
  take the children with them (paid nil while abroad; the other parent is not paid in their place). The projection sends
  the first period abroad that leaves the recipient non-resident at any month's beginning in the benefit year.

## Rounding

- Standard rules: docs/model/conventions.md, A form's precision and Splitting an amount at the cent.
- Only the indexed dollar amounts (E, Q thresholds and (c) amounts, N, O threshold; Ontario A and C dollar amounts) are
  rounded to the dollar, half up, after applying the ratio rounded to three decimals (s. 122.61(5)(b)(ii), (7); Ontario
  s. 23(3.6), (4)). Reduction rates are not indexed or rounded.
- Neither Act rounds the monthly or annual benefit, nor shared custody's half. The engine keeps each month's rate
  unrounded (`WorkingMoney`), pays each month via running-total cent rounding, and rounds annual totals and overpayments
  once from unrounded figures. Threshold tests (s. 122.61(2) under $20 and over half a cent; Ontario s. 104(6.2) under
  $2.01) compare exact unrounded amounts.
- CRA's published CCB examples truncate the reduction to the cent before subtracting, which can differ by 1 cent from
  the Act (e.g. Martha at $100,000: $4,485.11 in CRA's example vs. $4,485.10 under the Act).

## Indexing and years

- Pre-first-stored-year refusal and standard unrounded indexing chain: docs/model/conventions.md, Published and
  projected years.
- July 2025 and July 2026 are published (`reference/benefits/child/2025` and `2026`, with `unrounded` values chained
  from the enacted amounts by CRA's published ratios). Earlier years (2016-2024) are refused because they include
  unmodelled COVID supplements (s. 122.61(1.01), (1.2)).
- Each July-to-June benefit year indexes from the prior year's unrounded amounts using `inflationRate` (or the
  simulation's `prices` ratio), rounded to three decimals (s. 122.61(5); Ontario s. 23(3.5)).

## In the projection

- `ChildBenefitRequests` builds each recipient's request from the plan's dependants, shared-custody runs (refusing
  shared custody while both parents are cohabiting spouses, s. 122.6), OAS non-residence periods, and post-base-year
  cohabitation events (`LifeEvents.findSpouseAtEndOf`, unions, separations, deaths).
- `ChildBenefitSchedule` reads base-year net and adjusted incomes from `BaseYearIncomes` (`opening.yearBefore` and
  `opening.twoYearsBefore` seed pre-plan base years at plan start so benefits can run from the plan's first year; where
  omitted, benefits start the July after the plan's first year) and books payments on CRA's dates.
- A child's death (`Dependant.lifeExpectancy`) is sent to this calculator (`died` and `eligibleImmediatelyBeforeDeath`,
  from the month-of-death recipient) and to the sales tax credits, matching the CPP link below (ITA s. 122.62(9) to
  (12)); custody runs continue after death as they stood at death (Ontario s. 103.14 reads the facts "but for their
  death"). A parent's death is also read (the child passes to the other parent from the month after).
- **Reassessment**: Each benefit year reads its base year's return as assessed by the end of the prior year. A rework of
  last year known at this year's end reruns July-December with `refunded` through December; the resulting `overpaid` is
  settled with the next balance (same reassessment convention as docs/model/sales-tax-credits.md). Ontario's $2
  repayment test (s. 104(9)) reads the cumulative 12-month excess across reworks.
- **CPP link**: CPP's family allowance months (docs/model/cpp.md) read `ChildBenefitRules`: the months a plan's child is
  counted as a parent's qualified dependant are this calculator's (`countedMonths`), the child built as the requests
  build it (`ChildBenefitRequests.child`, over its life) with its death (on its `lifeExpectancy` year's December 31): to
  the death's month, and the six after it that ITA s. 122.62(9) and (10) deem, (10)(b)'s eligibility and residence on
  the day and (10)(c)'s residence at each month's beginning included. Each of the parent's periods of having ceased to
  reside (OAS `CEASED_TO_RESIDE`) is read as one request's departure and return, a month counted where none bars it. CPP
  Regulations s. 77(1)(c)'s "the person who, under section 122.62 ..., is considered to be an eligible individual" takes
  in (10)'s deemed recipient. A `familyAllowanceRecipientId` (s. 77(1)(a): the spouse who "remained at home during that
  period as the child's primary caregiver") takes the months to the death's month alone: no one remains at home as the
  caregiver of a child who has died, so the deemed months are (c)'s, the counted parent's (a reading of s. 77(1)(a)'s
  words; the one not taken keeps the named spouse to the sixth month).

## Verification

- Verified per docs/model/README.md, How each calculator is verified, against CRA's July 2026 CCB/CDB/OCB published
  examples (`src/test/resources/published/child-benefits/`, using `sourceRounds` where CRA truncates reductions to the
  cent), its worked examples (`ChildBenefitWorkedExamplesTest`: whole cases worked from the Acts before the engine ran,
  across residence, shared custody, the lump sum, a child's death and a change of marital status), and
  unit/validation/rule tests (`ChildBenefitRulesAndValidationTest`, including all validator refusals,
  `ChildBenefitPublishedExamplesTest`, `ChildBenefitRulesTest`) passing JaCoCo branch coverage (at least 95% on
  calculation and validation classes, enforced by `tools/check.sh`) and PIT mutation testing. The endpoint keeps its
  `wire-contract` snapshot and one `invalid-*` scenario (`invalid-year-before-first-stored-table`) for the 400
  error-response wire shape.
