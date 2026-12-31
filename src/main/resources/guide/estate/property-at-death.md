---
title: "Property at death"
order: 4
operations:
  - estate-property-at-death
  - estate-property-at-death-years
---

The property at death calculator (the `estate-property-at-death` tool and `/api/v1/estate/property-at-death`) takes the
date of death and each thing the deceased held: its kind (capital property other than personal-use property, a principal
residence, an RRSP, a RRIF, a TFSA, an FHSA), its value immediately before the death, its adjusted cost base, the
deceased's share of it, and who it passes to (the estate, the spouse, a named financially dependent child or grandchild,
a spouse trust under the will, or the spouse as the RRIF's successor annuitant or the TFSA's or FHSA's successor
holder). Capital property is deemed sold at its value (s. 70(5)) unless it passes to a spouse or spouse trust, when it
rolls over at its cost (s. 70(6)); the legal representative can elect out of that (s. 70(6.2)). A residence gives the
number of years it was owned and the calendar years designated as the principal residence (Form T1255, the legal
representative's designation), each on one residence only: one more than the years designated, over the years owned, of
the gain is exempt (s. 40(2)(b)); designated for no year, none is; its loss is nil. A residence owned before 1982 isn't
covered (s. 40(6)), nor is other personal-use or listed personal property. An RRSP's or RRIF's value is the deceased's
income (T4RSP box 34, T4RIF box 18) unless paid directly to the spouse (T4RSP box 18, T4RIF box 16) or to a financially
dependent child or grandchild (T4RSP box 28, T4RIF box 22; s. 146(1) "refund of premiums", s. 146.3(1) "designated
benefit"), who reports it instead and may deduct qualifying transfers under s. 60(l): a spouse transfers to an RRSP (if
not over 71 at the end of the year, s. 146(2)(b.4)) or a RRIF, and an infirm dependent child or grandchild transfers to
an RRSP (up to 71), RRIF or qualifying annuity (and a RRIF's unpaid minimum amount for the year cannot be transferred,
s. 146.3(6.11)); a non-infirm dependent child or grandchild under 18 may transfer only to a term-to-18 annuity (s.
60(l)(ii)(B), (v)(B.1), also capped by unpaid RRIF minimums). A child or grandchild is presumed not financially
dependent if their preceding-year net income (T1 line 23600) exceeded the preceding year's unreduced federal basic
personal amount (s. 118(1.1) F), plus the base disability amount when financially dependent by mental or physical
infirmity (s. 146(1.1)). Left to a spouse trust, an RRSP's or RRIF's value is the deceased's income, the trust not being
the spouse (s. 146(1), 146.3(1)). Nothing is taxed on a TFSA at death, left to a spouse trust too, the trust being no
successor holder or survivor (s. 146.2(1)). An FHSA rolls over to a spouse who transfers it or becomes successor holder,
and otherwise is taxed to the beneficiary on T4FHSA box 24 / T1 line 12906 (s. 146.6(14)).

Depreciable property, a rental's or a business's, gives its class, its capital cost and its value, and whether it's a
building; each class gives its own name, its Schedule II number, what it earns income from (the rental, on Form T776, or
a business, a profession or commissions, on Form T2125, with the business's name), and its undepreciated capital cost at
the start of the year and the year's additions (Area A columns 2 and 3: the deceased's own share where co-owned), with
every property in it, since all of it is disposed of at the death. Several classes can have one number: each business's
property and the rental's are apart, and a rental building costing
{source "Income Tax Regulations s. 1101(1ac)": $50,000} or more is a class of its own (Income Tax Regulations s.
1101(1), (1ac)). Each property's proceeds are its value, or, passing to the spouse or a spouse trust, the lesser of its
capital cost and its share of the class's undepreciated capital cost (s. 70(6)(d)(i)), worked in the order the
properties are listed (the legal representative's choice). What's left of the class is recaptured capital cost allowance
where negative (s. 13(1); T776 line 9947, T2125 line 8230) or a terminal loss (s. 20(16); T776 line 9948, T2125 line
9270), either way on the final return as net rental income (line 12600), business income (13500), professional income
(13700) or commission income (13900); proceeds over the capital gain, and there's no capital loss. A building names the
land under it: where its value would leave a terminal loss, the land's gain makes it up first (s. 13(21.1)(a)), less the
gains realized on the land in the three years before by the deceased or someone related; a building whose land isn't
held but was owned by the deceased or someone related has half its terminal loss (s. 13(21.1)(b)). The heir takes it at
its value (the spouse at the rollover's proceeds); for capital cost allowance, at the deceased's capital cost where
that's more, the difference treated as allowance already claimed (s. 70(5)(c), (d)). A residence partly rented out since
it was bought gives the rented share of its use, the class of its building's share, the building's capital cost and the
building's value: that share of the building is depreciable property at that share of its cost and value (s. 13(7)(c)),
that share of the land capital property, and the rest the residence, its exemption reaching it (s. 45(1)(b)). CRA's
practice (Income Tax Folio S1-F3-C2, ¶2.59 to 2.61): a use to earn income that is ancillary to the home's use as a
residence, with no structural change and no capital cost allowance claimed on it, keeps the whole home a principal
residence; such a home is entered with no rented share. Not covered: what the law asks of property at a death that a
household's deaths never meet, Class 10.1, 14.1 and 54 vehicles, and a change in how much of a residence is rented.

## Fields

- `PropertyAtDeathCalculator.PropertyAtDeathRequest.residentInCanadaImmediatelyBeforeDeath`: Whether the deceased was
  resident in Canada immediately before death, which a rollover to a spouse or a spouse trust needs (s. 70(6)). Left
  out, true.
- `PropertyAtDeathCalculator.PropertyAtDeathRequest.inflationRate`: Constant yearly inflation rate used when indexing s.
  146(1.1) financial-dependency thresholds beyond published personal tax years. Left out, `0`.
- `PropertyAtDeathCalculator.PropertyAtDeathRequest.prices`: Preceding years' Consumer Price Index factors used when
  projecting s. 146(1.1) thresholds across years. Left out, none supplied (`inflationRate` applies).
- `PropertyAtDeathCalculator.PropertyAtDeathRequest.childrenOrGrandchildren`: Children or grandchildren of the deceased
  named as recipients when any property has `passesTo` equal to `CHILD_OR_GRANDCHILD`. Left out, none.
- `PropertyAtDeathCalculator.Spouse.residentInCanadaImmediatelyBeforeDeath`: Whether the spouse or common-law partner
  was resident in Canada immediately before the deceased's death, which a rollover to them needs (s. 70(6)(a)). Left
  out, true.
- `PropertyAtDeathCalculator.Spouse.birthDate`: The surviving spouse's date of birth, used to fill `age` at the end of
  the year of death when `age` is omitted.
- `PropertyAtDeathCalculator.Spouse.age`: The surviving spouse's whole age reached at the end of the year of death:
  transfers to their own RRSP are disallowed above 71 (s. 146(2)(b.4)). Left out (and no `birthDate`), taken as within
  the limit.
- `PropertyAtDeathCalculator.ChildOrGrandchild.id`: Identifier for the child or grandchild, referenced by
  `Property.childOrGrandchildId`.
- `PropertyAtDeathCalculator.ChildOrGrandchild.birthDate`: The child or grandchild's date of birth, used to fill `age`
  at the end of the year of death when `age` is omitted.
- `PropertyAtDeathCalculator.ChildOrGrandchild.age`: Whole age at the end of the year of death: term-to-18 annuities
  require under 18 (s. 60(l)(ii)(B)), and infirm transfers to an RRSP require 71 or under (s. 146(2)(b.4)).
- `PropertyAtDeathCalculator.ChildOrGrandchild.infirm`: Whether the child or grandchild was financially dependent by
  reason of mental or physical infirmity immediately before death (s. 146(1.1), 146.3(6.11), 60(l)(v)(B)). Left out,
  false.
- `PropertyAtDeathCalculator.ChildOrGrandchild.previousYearIncome`: Their net income (T1 line 23600) for the taxation
  year preceding death, tested against the s. 146(1.1) limit unless `financiallyDependent` is given. Left out, `0`.
- `PropertyAtDeathCalculator.ChildOrGrandchild.financiallyDependent`: Explicit financial-dependency determination (s.
  146(1.1)); left out, presumed dependent if and only if `previousYearIncome` did not exceed A + B.
- `PropertyAtDeathCalculator.DepreciableClass.classNumber`: The Schedule II class of the depreciable property (Class
  10.1, 14.1 and 54 aren't covered).
- `PropertyAtDeathCalculator.Property.type`: What the property is: capital property, a principal residence, depreciable
  property, an RRSP, a RRIF, a TFSA or an FHSA.
- `PropertyAtDeathCalculator.Property.fairMarketValue`: The property's whole value immediately before the death.
- `PropertyAtDeathCalculator.Property.adjustedCostBase`: The property's whole adjusted cost base; capital property and a
  residence only (depreciable property's is its capital cost, s. 54 "adjusted cost base" (a)). Left out, 0.
- `PropertyAtDeathCalculator.Property.deceasedShare`: The deceased's interest in the property, held jointly or in common
  with others; 1 for an RRSP, RRIF, TFSA or FHSA. Left out, 1.
- `PropertyAtDeathCalculator.Property.passesTo`: Who the property goes to as a consequence of the death: the estate (or
  anyone else), the spouse, a named child or grandchild (`CHILD_OR_GRANDCHILD`), a trust for the spouse, or the spouse
  as a RRIF's successor annuitant or a TFSA's or FHSA's successor holder. Left out, the estate.
- `PropertyAtDeathCalculator.Property.childOrGrandchildId`: When `passesTo` is `CHILD_OR_GRANDCHILD`, the matching `id`
  in `childrenOrGrandchildren`.
- `PropertyAtDeathCalculator.Property.childOrGrandchildTransfersTo`: An RRSP's or a RRIF's paid to a financially
  dependent child or grandchild: where they transfer it under s. 60(l) (`TERM_TO_18_ANNUITY`, `RRSP`, `RRIF` or
  `ANNUITY`). Left out, not transferred.
- `PropertyAtDeathCalculator.Property.vestedIndefeasibly`: Whether the property is shown, within 36 months of the death,
  to have vested indefeasibly in the spouse or the trust (s. 70(6)); a rollover needs it. Left out, true.
- `PropertyAtDeathCalculator.Property.residentInCanadaInAcquisitionYear`: A residence's: whether the deceased was
  resident in Canada in the year of its acquisition date (s. 40(2)(b)(B)(i)). Left out, true.
- `PropertyAtDeathCalculator.Property.designatedYears`: A residence's: the calendar years designated as the deceased's
  principal residence while resident in Canada, as the legal representative designates them on Form T1255 (s. 54
  "principal residence" (c)). Left out, none designated, so never a principal residence and its whole gain taxed.
- `PropertyAtDeathCalculator.Property.spouseTransfersTo`: An RRSP's, a RRIF's or an FHSA's paid to the spouse: where the
  spouse transfers it directly as s. 60(l) or s. 146.6(7) allows, to their own `RRSP` (line 20800; only while not over
  71), `RRIF`, or `FHSA`. Left out, not transferred.
- `PropertyAtDeathCalculator.Property.classId`: Depreciable property's, and a residence's with incomeUseShare (its
  building's): the id of its class, among depreciableClasses.
- `PropertyAtDeathCalculator.Property.subjacentLandId`: A building's: the id of the land under it or needed for its use,
  a capital property among the properties, disposed of with it, whose gain reduces a terminal loss on the building (s.
  13(21.1)(a)). Left out, no land the deceased held.
- `PropertyAtDeathCalculator.Property.capitalCost`: Depreciable property's: its whole capital cost to the deceased (s.
  13(21) "undepreciated capital cost" A). A residence's with incomeUseShare: its building's, part of its
  adjustedCostBase.
- `PropertyAtDeathCalculator.Property.minimumAmount`: A RRIF's: the minimum amount under it for the year of death (s.
  146.3(1), (6.11)'s B). Left out, 0.
- `PropertyAtDeathCalculator.Property.receivedInTheYear`: A RRIF's: what the deceased received out of it in the year
  before the death, included in their income (s. 146.3(5), (6.11)'s C). Left out, 0.
