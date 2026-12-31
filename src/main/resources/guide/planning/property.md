---
title: "Property"
order: 11
---

On the **Property** view (an optional Plan module): your home and any other property, at its market value (an online
estimate or a recent appraisal), its owner, its growth (empty: the shelter costs rate for a principal residence,
inflation for other property) and how it passes at death (under *Advanced*: under the primary will by default; held
jointly, outside the estate). Real estate situated outside the province its owner lives in at their death isn't in the
estate their province's probate is on (it's probated where it is, which the plan doesn't work out): pick its *Location
(province or state)* (a province or territory or a US state such as `CA-BC` or `US-FL`; left empty, the owner's
province). Tick *Principal residence* for the one property your family designates (its gain is tax-free); any other
needs its cost base (purchase price plus improvements), its gain taxed at death unless it passes to a spouse (or *Elect
out of spousal rollover* under *Advanced* elects out under ITA s. 70(6.2), taxing the deceased's share at death and
stepping the surviving spouse's cost base up to market value). Property is reported beside your other net worth, since
you won't spend it in retirement: the results show net worth with it and without it. Keep its running costs on the
**Spending & Savings** view.

## Fields

- `Property.type`: what it is: a home, a cottage, a rental or land.
- `Property.value`: its market value on the start date.
- `Property.adjustedCostBase`: its cost plus improvements; empty, its value at the start, so only later growth is taxed.
- `Property.principalResidence`: it is the household's principal residence; one at most, and its gain is exempt.
- `Property.passesBy`: how it passes at its last owner's death.
- `Property.electOutOfSpousalRollover`: elect on the deceased's final return not to use the spousal rollover (ITA s.
  70(6.2)), realizing the deceased's share's gain (or non-personal-use loss on a rental or land) at market value and
  stepping the surviving spouse's cost base on that share up to market value.
- `Property.provinceOrState`: where it is situated, a province or territory or a US state (its ISO 3166-2 code); empty,
  the province its owner lives in when it is acquired (the plan's start for one held before).
- `Property.acquired`: when the property was acquired (a DATE before the plan's start for one held before, or a
  `PlanDate` on or after the start for a dated purchase in the plan; empty, the plan's start). Homes and cottages
  acquired before 1982 are refused (ITA s. 40(6)).
- `Property.sold`: when the property is sold; empty, kept to the last death.
- `Property.sale`: sale terms when `sold` is given.
- `Property.Sale.commissionRate`: real estate commission as a share of the sale proceeds (ITA s. 40(1)(a)(i)).
- `Property.purchase`: purchase terms when `acquired` is on or after the plan's start.
- `Property.Purchase.otherClosingCosts`: other closing costs (legal fees, title insurance, and any municipal land
  transfer tax other than Toronto's) added to the property's adjusted cost base.
- `Property.Purchase.provincial`: province-specific purchase details for land transfer tax; its `_type` is the province
  code (for Ontario, set `toronto: true` to include Toronto Municipal Land Transfer Tax and first-time purchaser
  rebate).
- `Property.Purchase.fhsaQualifyingWithdrawals`: tax-free qualifying withdrawals by FHSA account id to fund a `HOME`
  purchase (ITA s. 146.6(1), T4FHSA box 20).
- `Property.Purchase.homeBuyersPlanWithdrawals`: tax-free Home Buyers' Plan withdrawals by RRSP account id to fund a
  `HOME` purchase (ITA s. 146.01, Form T1036).
- `Property.building`: opening depreciable building details (`capitalCost`, `classNumber` 1, 3, or 6, and opening
  `undepreciatedCapitalCost`) for a rental held before the plan (T776 Area A).
- `Property.Building.classNumber`: Schedule II building CCA class number (1, 3, or 6).
- `Property.rental`: rental income, T776 expenses (in start-year dollars), and change-of-use dates.
- `Property.Rental.growth`: annual growth rate for rents and expenses; empty, inflation.
- `Property.Rental.rentedFrom`: date the property begins earning rental income (change of use, ITA s. 45(1)(a)(i));
  empty, from the plan's start.
- `Property.Rental.rentedUntil`: date the property ceases earning rental income (change of use, ITA s. 45(1)(a)(ii));
  empty, until sold or death.
- `PlanDate.Sale.propertyId`: identifier of the property whose sale date this event follows (`_type: "SALE"`).
- `Taxpayer.Opening.principalResidenceYearsDesignated`: taxation years already designated as a principal residence on
  properties disposed of before the plan's start (T2091(IND), ITA s. 54 "principal residence" (c)(ii)(B)).
- `Taxpayer.Opening.homeOwnedSince`: last calendar year before the plan's start in which the taxpayer or their spouse
  owned a home the taxpayer occupied (for the ITA s. 118.05 home buyers' amount; empty, none).
- `ProjectionRequest.realPropertyPolicy`: policy for choosing principal residence designations, CCA claims, and
  change-of-use elections (`MOST_GAIN_PER_YEAR_FIRST`, `IN_FULL`, and `ELECTED` by default).
- `Corporation.properties`: rental properties and land owned by a corporation (`HOME` and `COTTAGE` are refused under
  ITA s. 15(1)). Rents, expenses, and CCA feed specified investment business income (s. 125(7), 129(4)); gains on sale
  or wind-up feed aggregate investment income and the capital dividend account (s. 89(1)(a)).
