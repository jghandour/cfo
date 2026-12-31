# Property at death

## Scope

- Covered: a resident individual's capital property, depreciable property (rental or business, including Class 55 other
  zero-emission vehicles, as s. 13(7)(i) reaches only passenger vehicles), principal residence, unmatured RRSP, RRIF,
  TFSA, and FHSA at death, each passing to the estate (or another beneficiary), the spouse, a named child or grandchild
  (with s. 146(1.1) financial-dependency test and s. 60(l) rollovers for RRSPs and RRIFs), a spouse trust under the will
  (registered plans and TFSAs left to a spouse trust are worked as the estate's), or the spouse as RRIF successor
  annuitant or TFSA/FHSA successor holder, all at fair market value immediately before death.
- Not covered: `src/main/resources/scope/estate-property-at-death.json` and docs/model/README.md, Scope (RDSP rollovers
  under s. 60.02, joint designations under ss. 146(8.1) and 146.3(1)(a), post-death plan value changes, lifetime benefit
  trusts under s. 60.011, pre-1982 residences under s. 40(6), and Classes 10.1, 14.1, and 54).

## Sources

- Income Tax Act ss. 13(1), (7)(c), (21) "undepreciated capital cost", (21.1), 20(16), 39(1)(b), 40(1), 40(2)(b),
  (g)(iii), 45(1)(b), 46(1), 54 "adjusted cost base", "principal residence", "personal-use property", 60(l), 70(5), (6),
  (6.2), 118(1.1), 118.3(1), 146(1) "refund of premiums", (1.1), (2)(b.4), (8), (8.8), (8.9), 146.2(1), (9), 146.3(1)
  "designated benefit", (5), (6), (6.11), (6.2), 146.6(13), (14), 248(1) "cost amount", 257; Income Tax Regulations ss.
  1100(14) "rental property", 1101(1), (1ac) (`src/test/resources/law/`).
- T4040 (2025), Chapter 5 Charts 6 and 7 and Example 2 (Martin and Élaine); T4011 (2023), lines 12900 and 13000 and
  deemed proceeds for depreciable property (the two trucks); T4079 (2026), T4RSP boxes 18, 28, 34 and T4RIF boxes 16,
  18, 22, 24; T1 Schedule 3; T776 (2025), Area A and lines 9947 and 9948; T2125 (2025), Part 1, Area A and lines 8230
  and 9270, endnote 3 (`src/test/resources/forms/`).

## How it works

- Each property is the deceased's share of it (`deceasedShare`), its value and cost that share of the whole.
- Capital property is deemed disposed of immediately before death for fair market value, and the recipient acquires it
  at that value (s. 70(5)(a), (b)). Where it passes to the spouse or a spouse trust, the deceased and spouse were
  resident in Canada immediately before death (a spouse trust is one s. 70(6)(b) describes), and it vests indefeasibly
  within 36 months, it is disposed of for its adjusted cost base and the spouse or trust takes it at that cost (s.
  70(6)(d)(ii)), unless the legal representative elects to have s. 70(5) apply (s. 70(6.2)). A spouse trust is taken as
  resident (the request has no field for it). The election and `vestedIndefeasibly: false` are refused on anything but
  capital property (a residence and depreciable property included) passing to the spouse or a spouse trust, and anything
  passing to the spouse, a spouse trust or a successor is refused where the request has no `spouse` (`passesTo` must be
  `ESTATE`).
- A principal residence is personal-use property: its cost base and proceeds are each at least $1,000 (s. 46(1)), its
  gain is A − A × B / C (s. 40(2)(b): B is one plus the years designated, the one only where the deceased was resident
  in Canada in the acquisition year (`residentInCanadaInAcquisitionYear`, left out: true); C is the years owned), nil
  where negative (s. 257), and a loss is nil (s. 40(2)(g)(iii)). Designated years are calendar years, as the legal
  representative designates them on Form T1255 (T1 Schedule 3, Part 2), within the years owned (the last `yearsOwned` to
  the year of death, none before 1982: s. 40(6) isn't covered, and a residence owned from before is refused on
  `yearsOwned`), each on one residence only (s. 54 "principal residence" (c)(ii)), and each during which the deceased
  was resident in Canada. Left out or empty, none: a residence designated for no year was never a principal residence
  (s. 54 (c)), so s. 40(2)(b) does not apply and its whole gain is taxed.
- A residence regularly used in part to earn income since acquisition (`incomeUseShare`) is split into three properties
  under its id. Under CRA's practice (Income Tax Folio S1-F3-C2 ¶2.59–2.61), an ancillary income-earning use with no
  structural change and no CCA claimed is not a change of use, so such a home is entered without `incomeUseShare`.
  Otherwise, the building's income share is depreciable property of its class (`classId`) at that share of `capitalCost`
  and `buildingFairMarketValue` (s. 13(7)(c)), worked with its land's share under s. 13(21.1)(a)
  (`subjacentLandOwnedNotAtArmsLength: true` is refused because both building and land are disposed of at death, so s.
  13(21.1)(b) cannot apply); the land's income share is capital property at that share of the land's cost
  (`adjustedCostBase` less `capitalCost`), value (the rest of `fairMarketValue`), and `capitalGainsWithinThreeYears` (s.
  13(21.1)(a)(i)(B)); and the remainder is the residence at that share of its cost and value (s. 45(1)(b)), subject to
  ss. 46(1) and 40(2)(b). The building's income share is rental property — requiring a separate class when costing
  $50,000 or more (Reg. 1101(1ac)) — only where the home is used principally to earn rent (Reg. 1100(14)(a): more than
  half its use).
- An RRSP's value is deemed received by the deceased (s. 146(8.8), T4RSP box 34). Paid directly to the spouse, it is a
  refund of premiums (s. 146(1) "refund of premiums" (a); T4RSP box 18), deducted from the deceased's amount (s.
  146(8.9)) and included in the spouse's income (s. 146(8), line 12900), which the spouse deducts as transferred to
  their own RRSP (line 20800; only while not over 71 at the end of the year, s. 146(2)(b.4)) or to a RRIF or qualifying
  annuity (line 23200; s. 60(l)). Paid to a financially dependent child or grandchild, it is also a refund of premiums
  (s. 146(1) "refund of premiums" (b); T4RSP box 28), deducted on the final return (s. 146(8.9)) and included on the
  child or grandchild's line 12900 (with s. 60(l) deductions below). Paid to a non-dependent child or grandchild, it
  stays on the deceased's final return.
- A RRIF taken on by a successor annuitant is nothing at death (s. 146.3(6)). Otherwise its value is deemed received by
  the deceased (T4RIF box 18, line 13000), less a designated benefit paid to the spouse (T4RIF box 16, line 11500, T4040
  Chart 7) or to a financially dependent child or grandchild (T4RIF box 22, line 13000; ss. 146.3(1), (6.2)). The spouse
  or infirm child or grandchild (s. 60(l)(ii)(A)) may transfer its eligible amount (s. 146.3(6.11), T4RIF box 24: the
  benefit less the unpaid minimum amount for the year) to their RRSP (only while not over 71 at year-end, s.
  146(2)(b.4), line 20800) or to their RRIF or qualifying annuity (line 23200; s. 60(l)(v)(B.2)). For a non-infirm child
  or grandchild, T4RIF box 24 is nil under s. 146.3(6.11), while s. 60(l)(v)(B.1) allows a deduction on line 23200 for a
  term-to-18 annuity limited to what was included from RRSPs and RRIFs less unpaid RRIF minimums (the difference between
  designated benefits and what s. 146.3(6.11) would give if it applied).
- Financial dependency of a child or grandchild (s. 146(1.1)): unless `financiallyDependent` is explicitly supplied
  ("unless the contrary is established"), a child or grandchild whose net income in the taxation year preceding death
  exceeded the preceding year's unreduced federal basic personal amount (s. 118(1.1) F), plus the base disability amount
  ($6,180 indexed from 2002 under s. 117.1 = s. 118.3(1)) when `infirm` is true, is presumed not financially dependent.
- Child or grandchild transfers (`childOrGrandchildTransfersTo`): non-infirm qualifying survivors may transfer only to a
  term annuity to age 18 (`TERM_TO_18_ANNUITY`, s. 60(l)(v)(B.1)) and only while under 18 at the end of the year of
  death (s. 60(l)(ii)(B)); a transfer for one who isn't financially dependent is refused
  (`childOrGrandchildTransfersTo`); infirm qualifying survivors may transfer to an `RRSP` (while not over 71 at
  year-end, s. 146(2)(b.4)), `RRIF`, `ANNUITY`, or (while under 18) `TERM_TO_18_ANNUITY`.
- A TFSA is nothing on the final return; a successor holder holds it on as their own (s. 146.2(1)). An FHSA transferred
  by a spouse or taken on by a successor holder rolls over tax-free (transferring to an FHSA requires the surviving
  spouse to be aged 18 to 71 at the end of the year of death, while becoming an FHSA successor holder requires the
  surviving spouse to be resident in Canada and at least 18 immediately after death — checked against `birthDate` when
  given — and not over 71 at year-end: s. 146.6(1) "holder" (b), "qualifying individual", "maximum participation
  period", (13)(b), (16)(a)(i)); otherwise distributions are taxed to the beneficiary on T4FHSA box 24 / T1 line 12906
  (s. 146.6(14)).
- Depreciable property belongs to a prescribed class (T776 Area A for rentals, T2125 Area A for businesses: opening UCC
  and additions, with no CCA in the year of death since nothing remains in the class at year-end). Classes are
  identified by `id`, not Schedule II number alone: property of the same number used in different businesses or in a
  business and a rental is in separate classes (Reg. 1101(1)), and a rental building (used principally to earn rent,
  Reg. 1100(14)(a)) whose capital cost to the deceased (their share if co-owned) is $50,000 or more is a separate class
  (Reg. 1101(1ac)). A business's building is not rental property, so Reg. 1101(1ac) leaves it in its class, while s.
  13(21.1) still applies. All properties in a class are disposed of in the request's order: each at fair market value
  (s. 70(5)(a)), or on a rollover to the spouse or a spouse trust at the lesser of its capital cost and its cost amount
  (its capital cost's share of remaining UCC, s. 70(6)(d)(i), 248(1) "cost amount" (a), negative balance nil by s. 257).
  Each removes the lesser of its proceeds and capital cost from the class (s. 13(21) "undepreciated capital cost" F);
  the remainder is recaptured if negative (s. 13(1), T776 line 9947, T2125 line 8230) or a terminal loss otherwise (s.
  20(16), T776 line 9948, T2125 line 9270), netting onto T1 line 12600 (rental), 13500 (business), 13700 (profession),
  or 13900 (commissions). Proceeds over capital cost are a capital gain; there is no capital loss (s. 39(1)(b)(i)). The
  recipient takes it at proceeds (`recipientCost`), and for ss. 13 and 20 only, at the deceased's capital cost where
  greater (`recipientCapitalCost`), the difference deemed allowed as CCA (s. 70(5)(c), (6)(e)).
- Terminal-loss restriction on buildings (s. 13(21.1)): a building whose value is below the lesser of its cost amount
  and capital cost, with its subjacent land (`subjacentLandId`) also disposed of at death, has proceeds equal to the
  lesser of (combined values less the lesser of the land's value and its cost less `capitalGainsWithinThreeYears`, not
  below nil, s. 13(21.1)(a)(i)(B)) and the greater of its value and that lesser of cost amount and capital cost; the
  land's proceeds are the remainder of combined proceeds, nil if negative (s. 13(21.1)(a)). With no land disposed of in
  the year, but subjacent land previously owned by the deceased or a non-arm's-length person
  (`subjacentLandOwnedNotAtArmsLength`), its proceeds are its value plus half the excess of the greater of cost amount
  and value over value (s. 13(21.1)(b)). Where cost amount exceeds capital cost, those proceeds can exceed capital cost:
  the class takes only capital cost (s. 13(21) F(a)) and the excess is a capital gain; because the trigger is the lesser
  of cost amount and capital cost, a value reaching capital cost ends (b) and that gain (implemented as written). Under
  s. 70(5)(d), the recipient takes the deceased's capital cost and the land at redetermined proceeds; land rolled over
  under s. 70(6)(d)(ii) keeps its ACB as the recipient's cost while its proceeds still fall by the gain shifted to the
  building (implemented as written).
- Schedule 3 line 19700 is gains less losses, and line 12700 applies the year's inclusion rate (nil on a net loss); net
  capital loss treatment on the final return is the personal tax calculator's.

## Readings

- Several buildings on one land: s. 13(21.1)(a) applies to each building reading the land's value immediately before
  disposition and cost amount without reference to s. 13(21.1), so order moves no building's proceeds; each building
  reduces the land's proceeds in turn, keeping combined proceeds equal to combined values.
- Order within a class: s. 70(6)(d)(i) leaves the disposition order to the legal representative (T4011), so properties
  are disposed of in the request's order, each cost amount taken from remaining UCC.
- Deemed registered-plan amounts are shown as the statute deems them (T4RSP box 34, T4RIF box 18 carry full value even
  when the spouse takes it all, with ss. 146(8.9) and 146.3(6.2) netted on lines 12900 and 13000; T4040 Example 2 yields
  the same lines).
- At the value at death, s. 146.3(6.2)'s formula equals the designated benefit itself (B + C − D = 0), and s.
  146.3(6.11)'s D is the recipient's benefit alone (each plan passes to one recipient).
- Age at the end of the year: both s. 146(2)(b.4) (over 71 at the end of the year of death cannot mature or contribute
  to an RRSP) and s. 60(l)(ii)(B) (annuity term at most 18 minus the child's whole age) test the whole age attained in
  the year of death (`year - birthYear` when derived from `birthDate`). When a spouse's `age` and `birthDate` are both
  omitted, the spouse is taken as within the age-71 limit; requests from the projection always supply `birthDate`.
- Whether a surviving spouse excludes a child or grandchild under s. 146(1) "refund of premiums" (b) / s. 146.3(1)
  "designated benefit" (b): neither provision excludes a financially dependent child or grandchild merely because a
  surviving spouse exists (s. 146(1) reads "(a) to an individual who was, immediately before the death, a spouse or
  common-law partner ... or (b) to a child or grandchild ..."), so passing an RRSP or RRIF directly to a financially
  dependent child or grandchild qualifies even when `spouse` is also given.
- Presumed non-dependency under s. 146(1.1): the statute reads "exceeded the amount determined by the formula A + B"
  (strictly `>`), rather than CRA T4040 / RC4177's loose "less than" wording; equality stays within the threshold.
- Non-infirm RRIF eligible amount and term-to-18 cap: s. 146.3(6.11) applies only to the spouse or an s. 60(l)(ii)(A)
  infirm child or grandchild, so `eligibleAmount` on the disposition (T4RIF box 24) is `0` for a non-infirm child or
  grandchild; meanwhile s. 60(l)(v)(B.1)(III) reduces the combined term-to-18 deduction across RRSPs and RRIFs by total
  designated benefits minus what s. 146.3(6.11) would have yielded ("if the taxpayer were described in paragraph (b)
  thereof").
- Pension credit for an older child or grandchild: under s. 118(7)(a)(iii) and s. 118(8)(d), an untransferred RRIF
  payment (the portion not deducted under s. 60(l)) received by a child or grandchild aged 65 or older qualifies for the
  s. 118(3) pension credit even when reported on T4RIF box 22 / line 13000 (`otherIncome`).
- s. 40(2)(b) applies only to a property that was a principal residence at any time; one designated for no year never
  was (s. 54 (c)), so it gets no "one plus".
- Schedule 3's per-category lines (13199, 13800, 15899, 17900) are omitted; the response gives per-property proceeds,
  cost, gain, and total line 19700.
- s. 46(1) applies only for Subdivision C: it affects the gain, not the recipient's cost under s. 70(5)(b) or (6)(d).
- An RRSP, RRIF, or TFSA passing to a spouse trust is worked as the estate's case (while its value still passes to the
  trust in `toSpouse`): a refund of premiums (s. 146(1)) and designated benefit (s. 146.3(1)) require payment to an
  individual qualifying survivor, not a trust (despite s. 104(2)), and a TFSA's tax-free rollover requires a survivor
  individual (s. 146.2(1), s. 207.01(1)). A lifetime benefit trust (s. 60.011) only affects s. 60(l) deductions and does
  not change this. Probate reads `passesBy`, not `passesTo` (docs/model/probate.md).
- A successor annuitant or holder must be the spouse (s. 146.2(1), T4040 Chart 7); any other beneficiary is `ESTATE`.

## Conventions

- In the projection: the plan's principal residence is designated for every year owned during which the deceased was
  resident in Canada at any time, any other home or cottage for none, and `yearsOwned` counts from `Property.acquired`
  (defaulting to the plan's start) to death (docs/model/estates.md). In `PropertyAtDeathRequests.pageRequest`, rentals
  and land are `CAPITAL_PROPERTY`. A spouse's transfer goes to the spouse's first-ranked rollover account
  (`spouseTransfersTo`): an RRSP, or the RRIF it has become by its stage in the year of death; nowhere if they have
  none.

## Rounding

- Follows docs/model/conventions.md, A form's precision: each form figure is written at the cent, half up, and
  subsequent lines read the written figure — deceased's share of value, ACB, and capital cost; depreciable cost amount
  (last property takes remainder); s. 13(21.1)(b) proceeds; T1255 principal residence exemption; T4RIF box 24; and
  line 12700. A partial-income residence's parts are written at the cent as whole figures first, then the deceased's
  share at the cent; `capitalGainsWithinThreeYears` is scaled by `incomeUseShare` at the cent, half up, onto the land's
  income share.

## Indexing and years

- `year` is the year of death, reading the inclusion rate from the personal tax tables (docs/model/personal-tax.md);
  preceding-year s. 146(1.1) thresholds read `tax/estate/federal.json` for `2024` and personal tax tables (or indexed
  values using `inflationRate`/`prices` for projected years) from `2025` onwards. A year before the first supported
  death year (`2025`) is refused (docs/model/conventions.md, Published and projected years, and indexing).

## In the projection

- The projection calls this calculator at every death (docs/model/estates.md, Rollovers): once for registered plans
  (supplying the surviving spouse's `birthDate`), once per non-registered account or TFSA, and once for real estate,
  setting `subsection70_5Elected` when `electOutOfSpousalRollover` is true on real estate passing to the surviving
  spouse (ITA s. 70(6.2)). A non-registered account's holdings are a property each, the deceased's share of it; where a
  holding's `electedOutOfSpousalRolloverShare` elects part of it, two (`<account>/<index>`, that share's complement, and
  `<account>/<index>/elected`, `subsection70_5Elected`, that share of the deceased's), all of it one with
  `subsection70_5Elected` (docs/model/estates.md, Rollovers). The estate page's request from a plan sends the account
  whole, or its rolled-over and elected units apart (`<account>/elected`) where only some are elected. Properties with a
  `building` pass their building (with `subjacentLandId` when land has cost or value) and `depreciableClasses` (Class 1,
  3, or 6 and UCC) from `RealPropertySales` as `DEPRECIABLE_PROPERTY`, rolling over building capital cost and UCC under
  s. 70(6)(e) on spousal rollovers or booking recapture (s. 13(1)) and terminal loss (s. 20(16)) to T1 line 12600; land
  and properties without a building are `CAPITAL_PROPERTY`. Registered plans (`RRSP`, `GROUP_RRSP`, `SPOUSAL_RRSP`,
  `LIRA`, `LIF`) and `FHSA` accounts may set `beneficiaryId` to name a child dependant: the projection sends the child
  in `childrenOrGrandchildren` (with prior-year net income from the child's previous return and `infirm` status), taxing
  a financially dependent child on T1 line 12900 (RRSP refund of premiums) or line 13000 (RRIF designated benefit),
  rolling an infirm dependent child's eligible amount tax-free into their own RRSP or RRIF under s. 60(l) when they have
  one, and taxing an FHSA distribution to a non-spouse beneficiary on T1 line 12906 (or on the estate's T3 line 12 where
  the estate takes it, ITA s. 146.6(14)).

## Verification

- Meets docs/model/README.md, How each calculator is verified: differential reference model (`PropertyAtDeathModel`)
  retired after passing JaCoCo branch coverage (95.8%, 610/637 branches across `DefaultPropertyAtDeathCalculator`,
  `DefaultPropertyAtDeathNormalizer`, `DefaultPropertyAtDeathRules`, `PassesAsTheLawAllows`, and request helpers) and
  PIT mutation testing (91% kill / 91% test strength, 0 uncovered) via Spring-free
  `PropertyAtDeathRulesAndValidationTest`, `PropertyAtDeathFormLinesTest`, and `PropertyAtDeathPublishedExamplesTest`;
  its coverage gate's tests are those and `PropertyAtDeathWorkedExamplesTest`.
- Published examples: T4011's deemed proceeds for depreciable property (`PropertyAtDeathPublishedExamplesTest`,
  `src/test/resources/published/property-at-death/`); T4040 Example 2 (Martin and Élaine) as a worked example at value
  at death (`PropertyAtDeathWorkedExamplesTest.anRrspToTheSpouseTransferredToTheirOwn`).
- Worked examples (`PropertyAtDeathWorkedExamplesTest`), each a whole case worked by hand from the law, cover capital
  property, principal residence (designated and rented in part), registered plans (including the over-71 spouse's
  transfer, a spouse trust, successors, and financially dependent minor/infirm and non-dependent children), and
  depreciable property with subjacent land, pooled and separate classes and spousal rollover.
- Validator refusals are tested in `PropertyAtDeathRulesAndValidationTest`; the endpoint keeps one `invalid-*` scenario
  for the 400 error-response shape alongside its wire contract (`wire-contract`, `wire-contract-children`: the
  depreciable classes and a child's income), which `PropertyAtDeathFormLinesTest` also adds up.
