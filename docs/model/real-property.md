# Real property

## Scope

- Covered: one owner's real property for a taxation year (`POST /api/v1/real-property`, MCP tool `real-property`):
  rental income and expenses (Form T776 and corporate rental income), building capital cost allowance, whole changes of
  use, capital gains and losses, the principal residence exemption, and flipped-property rules.
- Not covered: `src/main/resources/scope/real-property.json` and docs/model/README.md, Scope (principal residences
  acquired before 1982 under s. 40(6), the 1994 election adjustment D under s. 110.6(19), employer-relocation extensions
  under s. 54.1, land past half a hectare, non-compliant short-term rentals, and purpose-built residential rental
  accelerated classes).

## Sources

- Income Tax Act, R.S.C. 1985, c. 1 (5th Supp.), ss. 12(12) to (14), 13(1), 13(7), 13(21), 13(21.1), 18(1), 20(1)(a),
  20(1)(c), 20(16), 40(1), 40(2)(b), 40(2)(g)(iii), 40(4), 40(6), 45(1) to (4), 46(1), 54, 68, 129(4)
  (`src/test/resources/law/ita-2026-11-12.xml`).
- Income Tax Regulations, C.R.C., c. 945, ss. 1100(1)(a), 1100(2), 1100(3), 1100(11), 1100(12), 1101(1ac), 1104(4.01)
  (`src/test/resources/law/itr-2026-11-12.xml`).
- CRA Form T776 (`src/test/resources/forms/t776-2025.txt`), T1 Schedule 3
  (`src/test/resources/forms/t1-schedule-3-2025.txt`), and T4037 (`src/test/resources/forms/t4037-2025.txt`).

## How it works

- **Rental income and expenses**: Form T776 Part 3 and Part 4, lines 8141 to 9949, including 100% net before adjustments
  on line 9369 and the co-owner's share on amount 2 (T1 lines 12599 and 12600). A corporation's `corporateRentalIncome`
  is its net income from property under s. 9(1), which the planner carries into the corporation's aggregate investment
  income under s. 129(4).
- **Capital cost allowance**: building Classes 1 (4%), 3 (5%), and 6 (10%) (ITA s. 20(1)(a), Reg. 1100(1)(a), Reg.
  1101(1ac)), RIIP and half-year rule first-year adjustments (Reg. 1100(2), 1104(4.01)), short taxation year proration
  (Reg. 1100(3)), the rental-income CCA cap (Reg. 1100(11)) and corporate principal-business exception (Reg. 1100(12)),
  recapture (s. 13(1), T776 line 9947), terminal loss (s. 20(16), T776 line 9948), s. 13(21.1)(a) building/land
  reallocation on a building sold at a loss with subjacent land (either a separate `subjacentLandId` land property or
  embedded land within a combined building+land property), and s. 13(21.1)(b) half-loss restriction when subjacent land
  is retained.
- **Whole change of use**: ITA ss. 45(1) to (4) and 13(7)(a) to (b), with `ELECTED` or `NOT_ELECTED` policy, and s.
  45(4) bar on s. 45(3) when CCA was allowed after 1984.
- **Capital gains, principal residence exemption, and flipped property**: capital gains and losses (ITA ss. 39(1)(b)(i),
  40(1), 46(1), 40(2)(g)(iii)), mixed-use proportional splits on disposition and depreciable-class removal (ss.
  45(1)(b), 13(7)(c)), the principal residence exemption (ss. 40(2)(b), 40(4), 54) on T1 Schedule 3 lines 13599, 13800,
  15800, and 17900, and flipped-property rules (ss. 12(12) to (14), effective from 2023-01-01 under S.C. 2022, c. 19, s.
  2(4) and S.C. 2023, c. 26, s. 4(4)): sales and non-elected `CHANGE_OF_USE` dispositions of a housing unit located in
  Canada (`locatedInCanada`, default true) held under 365 days at a gain without a s. 12(13)(b) life event are deemed
  business income (an adventure or concern in the nature of trade) and inventory valued at cost (s. 10(1.01)), excluded
  from capital gains, the principal residence exemption, and depreciable classes (Reg. 1102(1)(b)).

## Readings

- **Section 45(3) does not suspend s. 13(7)(a)**: unlike s. 45(2), s. 45(3) suspends only s. 45(1)(a)/(c) and does not
  affect s. 13(7)(a), so a depreciable building in a class is still deemed disposed of at FMV on a to-personal change of
  use (triggering recapture under s. 13(1), or terminal loss under s. 20(16) subject to s. 13(21.1)(b) because the
  subjacent land is retained).
- **Deemed capital cost under s. 13(7)(b)**: a personal-use property beginning to earn income without a s. 45(2)
  election takes a deemed capital cost of the lesser of FMV and cost plus half the gain, even where s. 40(2)(b)
  sheltered the gain or s. 12(12) taxed it as business income, as written in the statute.
- **Principal residence `+1` rule**: included when designated only for non-resident year(s) by a taxpayer resident in
  the acquisition year (s. 40(2)(b)).
- **Flipped property and depreciable classes**: under Reg. 1102(1)(b), a flipped property is excluded from depreciable
  classes; a depreciable class mixing a flipped property with other buildings is refused, and prior-year UCC on a
  single-property flipped class is left untouched for reassessment. `RealPropertyCalculator` has no separate inventory
  flag, so s. 12(14) floors flipped business income at nil while losses on capital rentals remain capital losses
  (outside s. 12(12)).

## Conventions

- **Change-of-use election policy**: defaults to `ELECTED` (owner's decision, 2026-12-03), overridable to `NOT_ELECTED`.
- **Family-unit principal residence designation choice**: defaults to `MOST_GAIN_PER_YEAR_FIRST` (owner's decision,
  2026-12-03), overridable to `PROPERTY_SOLD_FIRST`.
- **Shared form-line precision**: the depreciable-class result names both T776 Area A's columns and T2 Schedule 8's
  (lines 200 to 220), and the dispositions' Part 3 columns are T1 Schedule 3's and T2 Schedule 6 Part 2's (lines 220 to
  250); both forms are held in cents as T776 is.

## Rounding

- Rental income, personal-portion expenses, co-owner shares, Reg. 1100(2) adjustments, CCA, recapture, terminal loss, s.
  13(7)(b) capital cost, capital gains, outlays, and the principal residence exemption `A × B / C` are rounded to cents,
  half up.

## In the projection

- `RealPropertySales` and `RealPropertyRequests` run real-property purchases, rentals, CCA, changes of use, sales,
  corporate real estate, and death dispositions in chronological order across the plan timeline.
- Dated purchases compute Ontario land transfer tax (`LandTransferTaxCalculator`, including Toronto Municipal Land
  Transfer Tax when `toronto` is true), add LTT and closing costs to ACB, fund net of mortgage advances (with optional
  FHSA qualifying withdrawals and HBP withdrawals), apply the s. 118.05 first-time home buyers' amount on T1 line 31270,
  and initialize depreciable building state when `buildingShareOfCost` is set.
- Rentals run each year (and through sale date in a sale year) via `RealPropertyCalculator`: T776 net rental
  income/losses (with mortgage interest and Class 1, 3, or 6 building CCA, updating UCC and `ccaAllowedAfter1984`),
  monthly rental cash flows, and corporate `corporateRentalIncome` / CCA (with short closing-year proration). Whole
  changes of use (`rentedFrom` / `rentedUntil`) route through `RealPropertyCalculator` (`ELECTED` or `NOT_ELECTED`),
  updating ACB, acquisition date, capital gains, and depreciable building state under ss. 45(1)–(4) and 13(7)(a)–(b).
- Sales and deaths track family-unit principal residence designations (`ResidenceDesignations`, reading
  `Property.acquired`, `opening.principalResidenceYearsDesignated`, and s. 40(4) spousal rollovers) via
  `RealPropertyCalculator`. Flipped-property gains under s. 12(12) flow as Form T2125 business income for individuals
  (T1 lines 13499/13500, Schedule 8 self-employed CPP under CPP Act s. 14(a), and RRSP earned income under s. 146(1))
  and as active business income under s. 125(7) for corporations. Deaths pass properties (and any depreciable building
  with subjacent land) to `PropertyAtDeathCalculator`, booking recapture or terminal loss to T1 line 12600 and rolling
  over building capital cost and UCC under s. 70(6)(e) when passing to a spouse.

## Verification

- Meets docs/model/README.md, How each calculator is verified: verified via JaCoCo branch coverage (95.5%, 399/418
  branches) and PIT mutation testing (94% kill / 94% test strength, 284/303, 0 uncovered) in Spring-free
  `RealPropertyCalculatorTest`, `RealPropertyPublishedExamplesTest`, and `RealPropertyWorkedExamplesTest` (wired by
  `RealPropertyTestUtils`), which also test validator refusals. Endpoint regressions are covered by its wire contract
  (`scenarios/real-property/wire-contract`) and `invalid-*` scenarios for the 400 error-response shape.
