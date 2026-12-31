# Sales tax credits

## Scope

- A benefit year before the first stored table (July 2025) is refused, on `benefitYear` (docs/model/conventions.md,
  Published and projected years).
- Not covered: docs/model/README.md, Scope (another province's credit, exclusions and facts the plan never reaches,
  within-year changes, the trillium benefit's energy credits' non-standard homes, and Ontario's January 2026 one-time
  top-up).

## Sources

- Income Tax Act ss. 117.1, 118(1), 122.5, 160.1, 252; Ontario Taxation Act, 2007 ss. 23, 98, 103.2-103.15; O. Reg.
  468/11 ss. 2-3; O. Reg. 37/09 s. 2(4); Interpretation Act s. 30 (stored in `src/test/resources/law/`). The credits
  themselves are the Acts' figures (`@Statute`).
- Ontario ON-BEN application (5006-TG E (25)) (stored in `src/test/resources/forms/`); CRA guide RC4210 and CRA's OSTC
  seniors' income threshold Q&A (their worked examples are in `src/test/resources/published/sales-tax-credits/`, not
  stored as forms).
- Reference data: `reference/benefits/credit/<year>/federal.json` and `on.json`.

## How it works

- **Canada Groceries and Essentials Benefit (GST/HST credit, ITA s. 122.5)**: Paid quarterly on July-to-June benefit
  years from the prior calendar year's adjusted income (without the s. 20(1)(ww) split-income deduction; other
  deductions apply before flooring at nil, s. 3(f)). The 25% statutory increase (s. 122.5(3.005)) runs through the July
  2030 benefit year (its amounts and thresholds indexed from July 2027, s. 117.1(2)(m.1)), after which the regular s.
  122.5(3) amounts and thresholds resume. The single supplement phases in on the recipient's own net income (s.
  122.5(3)(f)). A single parent receives the spouse amount for a child (s. 122.5(3.005)(c)) only if entitled to the s.
  118(1)(b) eligible dependant deduction for that child in the base year (`eligibleDependant`). Where a specified
  month's quarter is under $50 and later quarters are reasonably expected to be too, the expected quarters are paid as a
  lump sum (s. 122.5(3.1), (3.2)), and a later quarter pays only any excess over what was expected.
- **The January 2026 additional payment** (s. 122.5(3.004), (4.4); `additionalPayment` in
  reference/benefits/credit/2025): in January 2026, for the 2024 taxation year, 0.25 × (A − B) − C on January's
  household, A $1,047, $1,047 (the qualified relation, or (c)'s eligible dependant), $552 each other dependant and $552
  single supplement (phased in at 6% over $11,337), B 15% over $45,521, C the amount (3) deems paid in January; nil
  where negative (s. 257). For a shared-custody parent (3.05), half the total with and without the children shared. Paid
  with January's quarter (`groceriesAndEssentials.paid`, the month's `additionalPayment` its part) to the one the
  federal credit is paid to, in the same running total, and counted in what an overpayment compares.
- **Eligibility, household changes, and residence**: Paid for the recipient, their cohabiting spouse (`cohabitingFrom`,
  refused after either one's `died`, `separated`: breakdown separation of 90+ days from first day apart, s. 122.6), and
  children under 19 at the month's beginning (including the 19th birthday month unless born on the 1st, Interpretation
  Act s. 30). Eligibility requires being 19, married/common-law, or a parent living with their child before the month,
  and resident in Canada (and in Ontario for Ontario credits) at the month's beginning (s. 122.5(1), (2)(c); Ontario s.
  103.8(2)): one whose 19th birthday is a specified month's 1st has not "before the specified month, attained the age of
  19 years" and isn't "under the age of 19 years" at its beginning (Interpretation Act s. 30), so is neither an eligible
  individual nor a qualified dependant for it, from the next quarter an eligible individual (two readers). A death
  counts for the month of death (s. 122.5(2)(a)); leaving Canada (`leftCanada`) stops payments from the following month
  until the month after return. Only one spouse is designated for each credit (s. 122.5(5); Ontario s. 103.7): the first
  listed for the federal credit, and the senior (64+ at base year-end, s. 103.4(1)) for Ontario when only one spouse is
  a senior, else the first listed (`spouseDesignated`). If the designated spouse is ineligible in a month (dead or
  abroad), the other eligible spouse receives it. A `childOfBoth` stays with the other parent if the listed parent dies
  or leaves Canada (not after separation).
- **A child's death** (`died`): a child who "died before the specified month" is no qualified dependant (s.
  122.5(2)(a)): counted for the quarter (and, for Ontario's sales tax credit, the month, s. 103.5(1)) whose beginning it
  is alive at, one dying on the 1st among them, and not after; what turns on it goes with it ((c)'s amount for the
  eligible dependant, (e)'s supplement in full, the family threshold). Expected quarters (s. 122.5(3.1)(b)) know a death
  before the particular month's beginning, not a later one. Ontario's energy and property and Northern Ontario energy
  credits drop a child who died in or before the base year (s. 103.5(2)(b)) and count one who died after it as if alive
  (s. 103.14(1)(b), (2)), its runs after the death read as the facts but for it.
- **Shared custody**: Under s. 122.5(3.06) and Ontario s. 103.8(4), a shared-custody parent (`sharedCustody` month runs
  within `eligible` runs) receives the average of each credit with and without the shared children (a single parent with
  only shared children gets the single supplement in the half without them). Expected quarters under s. 122.5(3.1)(b)
  project custody and residence as they stand at the particular month.
- **Ontario trillium benefit (OSTC, OEPTC, NOEC)**: Combines the Ontario sales tax credit (s. 103.8), energy and
  property tax credit (ss. 103.9-103.11), and Northern Ontario energy credit (s. 103.12), paid together. For a senior
  (64+ at base year-end) with a spouse or child, OSTC and OEPTC use the seniors' income threshold where it exceeds the
  family threshold (s. 103.8(5), 103.10(5)): the maximum annual OAS (at 75+), GIS, and GAINS for a pensioner couple,
  rounded up to the dollar (s. 103.4(1)-(2); stored for published years, computed from the GIS calculator's maximums for
  projected years). A person's 12-month total of $2 or less is nil (s. 103.3(2)); $360 or less for base years 2024 and
  earlier (s. 103.3(3), O. Reg. 468/11 s. 2) or $500 or less for base years 2025 and later (s. 103.3(3.0.1), O. Reg.
  468/11 s. 3) is paid in one payment (bumped to $10 if over $2 and under $10); over that threshold is monthly unless
  `singlePayment` (s. 103.3(3.1), ON-BEN box 61060) defers payment to June (revoked on death or ceasing residence during
  the 12 months, s. 103.3(3.3)).
- **OEPTC and NOEC residence rules**: Read from `residence` (`rent`, `propertyTax`, `heldAtYearEnd`, `paidWhileRelated`,
  `formerPartner`) and Ontario's `OntarioResidence` (student residence, long-term care accommodation, reserve energy,
  Northern Ontario, senior homeowners' grant). Eligibility requires residence in Ontario at the month's beginning, being
  an eligible individual with 19 read as 18, and residence with a principal residence in Ontario on the base year's last
  day (`baseYearProvince`, s. 103.9(2)); dependants count under 18 or under 18 at base year-end (s. 103.5(2)-(3)).
  Occupancy cost is property tax + 20% of rent + $25 for a student residence (once per year, O. Reg. 37/09 s. 2(4));
  component F excludes the $25 and adds reserve energy and 20% of the individual's own care-home accommodation. For a
  couple at base year-end (s. 103.6(2)-(3)), NOEC is resolved first so that under s. 103.13(2) the individual whose OTB
  for the month includes NOEC receives OEPTC for the month (subject to s. 103.11(2), which restricts OEPTC to the senior
  when only one spouse is a senior, so if only the non-senior receives NOEC neither receives OEPTC); otherwise the
  priority is the senior homeowners' grant recipient (s. 103.13(1)), else the sole senior (s. 103.11(2)), else
  `spouseClaimsResidenceCredits`, else the OSTC recipient.
- **Reassessment**: With `refunded` supplied, `overpaid` is what was paid less the redetermined entitlement (ITA s.
  160.1(1)(a), no interest under (1)(b); Ontario s. 103.15(1), waived if $2 or less for the year under s. 103.15(2)).
  Negative values indicate a shortfall owed to the recipient. The province's part of `refunded` is
  `@StatuteByJurisdiction` with the province's `repayable`.

## Readings

- **The January 2026 payment's C**: C is "the amount that the eligible individual is deemed to have paid under
  subsection (3) during the specified month". Where January's quarter went into an earlier month's advance, (3.2) deems
  it "except for the purpose of this subsection, not to have been paid", so C is nil and the whole 0.25 × (A − B) is
  paid (two independent readers, fairly clear; the reading not taken subtracts the advanced quarter); where a later
  quarter pays an excess over what was expected, C is that excess. Where January is itself the advance's month, C is
  January's own quarter: (3.2) deems the later quarters paid in January, not (3), and its "not to have been paid"
  reaches only "those subsequent months" (two independent readers, one clear, one fairly clear; the readings not taken:
  the whole advance, or nil).
- **(3.05)'s halves floored**: each of (3.05)'s A and B is (3.004)'s formula, "0.25 × (A − B) − C", a formula s. 257
  deems nil where negative, before the two are added and halved (settled by two readers); C, the amount (3) (by (3.01))
  deems paid in January, is the same in both.
- **Occupancy cost and partner payments**: Under s. 103.4(3) and s. 103.6(1)-(3), a couple's residence credits follow
  the base year-end spouse for all 12 benefit months, while base-year occupancy cost counts all of the individual's own
  payments plus a partner's payments only for base-year months they were qualified relations (`paidWhileRelated`), and a
  deceased or separated base-year partner's via `formerPartner` (not counted for NOEC para. 5). Principal-residence
  status and student-residence status count if held by either spouse (s. 98(1)); Northern Ontario residence and the
  senior homeowners' grant belong to the paid individual (s. 103.12(2), 103.10(6), 103.13(1)), falling back to the
  partner's only if the paid individual gave no residence.
- **OEPTC/NOEC formula details**: Components G and M take the least of (a), (b), and (c) as written. Each month's credit
  is floored at nil, except NOEC shared-custody halves (s. 103.12(3) para. 3 X and Y), which are summed unfloored as on
  CRA's sheet. Shared-custody formulas for OEPTC/NOEC (ss. 103.9(4), 103.10(4), 103.12(3) para. 3) apply only when all
  dependants are shared and there is no qualified relation. Under s. 103.10(6), a senior who received the senior
  homeowners' grant has each month reduced by `(S + T - U) / 12`. NOEC requires residence in Northern Ontario at the
  month's beginning, the home there at base year-end, and qualifying payments (student residences excluded, s.
  103.12(2)).
- **Post-death continuation of OEPTC/NOEC**: Under s. 103.14, a person who dies after the base year with a qualified
  relation at the month's beginning retains positive OEPTC/NOEC months as if alive; the response includes those positive
  months after death, and the projection pays them to the surviving spouse.
- **Projected-year threshold oddity**: Taxation Act, 2007 s. 23(3.3) indexes s. 103.9(4)'s J ($22,500) and s.
  103.10(4)'s P ($27,500) separately from K and L ($20,000 and $25,000), each rounded to the dollar. In a projected
  year, J or P can exceed `(K + L) / 2` by $0.50 (e.g. July 2030 at 2.1%: J = $35,511 vs. average $35,510.50), making
  `H - J` negative and adding 1 cent (2% of $0.50) to the year. Kept as written.
- **Eligible dependant flag**: s. 122.5(3.005)(c) asks whether the individual was entitled to s. 118(1)(b) for the base
  year, so the projection sets `eligibleDependant` using the same test as personal tax (s. 118(4)(b): at most one
  claimant per child, via `eligibleDependantClaimantId` when separated parents share custody; a survivor of a December
  31 death was married all year).

## Conventions

- Running-total cent rounding so monthly/quarterly payments sum to the year: docs/model/conventions.md, Splitting an
  amount at the cent.
- **Ontario single payment month**: Where a trillium year at or under the small-annual threshold ($360 for base years
  2024 and earlier, s. 103.3(3); $500 for base years 2025 and later, s. 103.3(3.0.1)) is paid in one lump sum, it is
  paid in the first month whose credit rounds to at least 1 cent (half a cent or more). A deferred `singlePayment` (s.
  103.3(3.1)) is paid in June.
- **Residence inputs**: the shared request fields' rent and property tax are `@FormLineByJurisdiction`: each province's
  own benefit has its form's lines for them (Ontario's `benefitCredits`: ON-BEN 61100 and 61120); Ontario-specific
  residence lines (61040, 61140, 61210, 61230) sit on `OntarioResidence` (`singlePayment`, ON-BEN line 61060, sits on
  `SalesTaxCreditsRequest.Person`).
- **Reassessment settlement**: A redetermined overpayment is settled with the next tax balance (or in the estate's final
  year tax owing if discovered after the last year settles), assigned to the person paid at year-end.
- **Projection household residence**: Budget expenses marked `RENT` or `PROPERTY_TAX` are assigned to the first taxpayer
  alive at base year-end (excluding one dying December 31), prorated by `baseYearMonthsRelated` for `paidWhileRelated`
  and `formerPartner` when the couple was together only part of the base year. The first listed spouse is treated as
  having paid the household's pre-union months in a union year.

## Rounding

- Standard rules: docs/model/conventions.md, A form's precision and Splitting an amount at the cent.
- Neither Act rounds monthly credits or annual totals. The engine keeps all credit formulas, occupancy costs, and
  components unrounded (`WorkingMoney`), evaluates payment thresholds ($50 quarter, $2 nil, $10 minimum, $360/$500 lump
  sum) on exact unrounded amounts, pays via running-total cent rounding, and rounds annual totals and overpayments once
  at the cent.

## Indexing and years

- Pre-first-stored-year refusal and standard unrounded indexing chain: docs/model/conventions.md, Published and
  projected years.
- Reference files (`reference/benefits/credit/2025` and `2026`) store published amounts and their `unrounded` chains
  (regular federal from 2003, Ontario from July 2011; verified at startup to round to the published figures). Projected
  July-to-June benefit years index from the prior year's unrounded amounts using `prices`; the 25% GST/HST increase's
  amounts and thresholds are indexed with the rest from July 2027 (s. 117.1(2)(m.1), "for a taxation year that begins
  after 2026": the year an amount of s. 122.5 is used for is the one its July falls in, as (3.005)'s own thresholds for
  July 2026, subsection (3)'s through 2026's factor, show; the words alone lean to the base taxation year, which would
  first index July 2028), each July the enacted amount by the years' factors, rounded once, reverting to regular
  thresholds in July 2031.

## In the projection

- Each claimant's request is built once per benefit year (shared across both calendar years it spans), reading the base
  year's assessed return as known at the end of the prior year (`BaseYearIncomes`, seeded at plan start from
  `opening.yearBefore` and `opening.twoYearsBefore`). No request is made for a claimant who died by base year-end or has
  no base-year return (s. 122.5(2)(a), (3)), so when pre-plan base years are omitted, credits start the July after the
  plan's first year.
- A child's death (`Dependant.lifeExpectancy`) is sent as `died` (December 31 of their last year), with custody runs
  continuing after death as they stood at death ("but for their death", Ontario s. 103.14).
- A superficial-loss rework of last year known at year-end reruns this year's months with prior payments in `refunded`,
  recording `overpaid` in `Reassessment.benefits` and `household.overpayments`. Multiple reworks in the same year
  redetermine the cumulative excess so Ontario's $2 test (s. 103.15(2)) reads the full-year total.
- Children with `sharedCustody` runs map month by month from `ChildBenefitRequests` (`eligible` and `sharedCustody`
  runs); other children live with the first parent alive at the benefit year's start. Taxpayer `provincialHome` maps
  directly to the provincial residence block.

## Verification

- Verified per docs/model/README.md, How each calculator is verified, against CRA's and Ontario's published examples
  (`src/test/resources/published/sales-tax-credits/`; Ontario's third trillium page example has no dollar figures and
  omits dates/income, so its rule is covered via CRA's Q&A Question 2), its worked examples
  (`SalesTaxCreditWorkedExamplesTest`: whole cases worked from the Acts before the engine ran, across the January 2026
  additional payment, a death, a departure, a birth, a union, shared custody and who of a couple the province pays) and
  unit/validation/rule tests (`SalesTaxCreditRulesAndValidationTest`, `SalesTaxCreditPublishedExamplesTest`) passing
  JaCoCo branch coverage (at least 95% on calculation and validation classes, enforced by `tools/check.sh`) and PIT
  mutation testing. Validator refusals are tested in `SalesTaxCreditRulesAndValidationTest`, while the endpoint keeps
  one `invalid-*` scenario for the 400 error-response shape alongside `wire-contract` (the trillium benefit's three
  credits) and `wire-contract-additional-payment` (a January 2026 additional payment).
