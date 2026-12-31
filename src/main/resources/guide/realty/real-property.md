---
title: "Real property"
order: 2
operations:
  - real-property
  - real-property-years
---

The real property calculator (the `real-property` tool and `/api/v1/real-property`) works out one owner's real property
for a taxation year: rental income and expenses (Form T776), capital cost allowance, recapture and terminal loss (Reg.
1100, ss. 13(1), 13(21.1), 20(16)), change of use (ss. 45(1) to (4), 13(7)(a) to (b)), capital gains on personal-use and
investment real estate, the principal residence exemption across the family unit, and the flipped property rules.

Not covered: principal residences acquired before 1982, the 1994 election adjustment D, employer-relocation extensions
beyond four years, excess subjacent land over one-half hectare, and the standalone corporate and override fields the
projection does not wire.

## Fields

- `RealPropertyCalculator.RealPropertyRequest.year`: The taxation year (1982 or later).
- `RealPropertyCalculator.RealPropertyRequest.owner`: The owner's type, residency, and corporate principal business
  status.
- `RealPropertyCalculator.RealPropertyRequest.taxationYearDays`: Days in a short taxation year (1 to 365) for Reg.
  1100(3) CCA proration; omit for a full 12-month year.
- `RealPropertyCalculator.RealPropertyRequest.properties`: Properties held, rented, changed in use, or disposed of in
  the year.
- `RealPropertyCalculator.RealPropertyRequest.depreciableClasses`: Depreciable building classes (Classes 1, 3, and 6)
  for T776 Area A / T2 Schedule 8 CCA, recapture, and terminal loss.
- `RealPropertyCalculator.Owner.type`: Whether the owner is an `INDIVIDUAL` or a `CORPORATION`.
- `RealPropertyCalculator.Owner.nonResidentYears`: Taxation years during which the owner was not resident in Canada
  (affecting the s. 40(2)(b) principal residence exemption numerator and +1 rule).
- `RealPropertyCalculator.Owner.principalBusinessRealProperty`: Whether a corporate owner's principal business is
  leasing, rental, development, or sale of real property owned by it (Reg. 1100(12), lifting the Reg. 1100(11) rental
  loss cap on CCA).
- `RealPropertyCalculator.Property.type`: Kind of property (`HOUSING_UNIT`, `LAND`, or `OTHER_BUILDING`).
- `RealPropertyCalculator.Property.acquisitionDate`: Date the owner last acquired or reacquired the property.
- `RealPropertyCalculator.Property.ordinarilyInhabited`: Whether the housing unit was ordinarily inhabited while owned
  by this owner (s. 54 "principal residence" (a); default true).
- `RealPropertyCalculator.Property.locatedInCanada`: Whether the property is located in Canada (s. 12(13)(a)(i); default
  true). Flipped-property business income applies only to housing units located in Canada.
- `RealPropertyCalculator.Property.incomeUseShare`: Share of the property used to earn rental income (0 to 1); omit for
  0 on personal-use property or 1 otherwise.
- `RealPropertyCalculator.Property.building`: Depreciable building details (capital cost, CCA class, subjacent land).
- `RealPropertyCalculator.Property.rental`: Rental income and expenses for the year (Form T776 Part 3 and Part 4).
- `RealPropertyCalculator.Property.changeOfUse`: Whole change of use during the year (ITA ss. 45(1) to (4), 13(7)).
- `RealPropertyCalculator.Property.yearsDesignated`: Taxation years designated as the owner's principal residence
  (T2091(IND) / T1255); omit to let `policy` choose, or pass an empty list to designate none.
- `RealPropertyCalculator.Building.classId`: Identifier of the depreciable class in `depreciableClasses`; omit for a
  non-depreciable home.
- `RealPropertyCalculator.Building.subjacentLandId`: Identifier of the subjacent `LAND` property in `properties` for ITA
  s. 13(21.1)(a) reallocation on a building loss.
- `RealPropertyCalculator.Rental.coOwnerShare`: This owner's share of net rental income (0 < share <= 1; default 1).
- `RealPropertyCalculator.ChangeOfUse.date`: Date of the change of use in the request's taxation year.
- `RealPropertyCalculator.ChangeOfUse.toIncome`: True when personal property begins earning income (s. 45(1)(a)(i));
  false when rental property becomes personal-use / principal residence (s. 45(1)(a)(ii)).
- `RealPropertyCalculator.ChangeOfUse.election`: Whether to make the s. 45(2) or s. 45(3) election; omit to let
  `policy.changeOfUse` choose.
- `RealPropertyCalculator.DepreciableClass.id`: Unique identifier for this depreciable class in the request.
- `RealPropertyCalculator.DepreciableClass.classNumber`: Schedule II building CCA class number (1, 3, or 6).
- `RealPropertyCalculator.DepreciableClass.additions`: Current-year additions to the class.
- `RealPropertyCalculator.DepreciableClass.hasPropertyAtYearEnd`: Whether at least one property remains in the class at
  year-end (for s. 20(16) terminal loss); omit to infer from dispositions and additions.
- `RealPropertyCalculator.ClassAddition.availableForUse`: Date the addition became available for use in the taxation
  year.
- `RealPropertyCalculator.Disposition.date`: Date of disposition in the request's taxation year.
- `RealPropertyCalculator.Disposition.kind`: Whether the disposition is a `SALE`, `CHANGE_OF_USE`, or `DEATH`.
- `RealPropertyCalculator.RolledOverFrom.acquisitionDate`: The deceased spouse's acquisition date carried over under ITA
  s. 40(4)(a) after a s. 70(6) rollover.
- `RealPropertyCalculator.RolledOverFrom.deemedPrincipalResidenceYears`: Taxation years deemed the survivor's principal
  residence under ITA s. 40(4)(b)(i).
- `RealPropertyCalculator.RealPropertyRequest.familyUnitYearsDesignated`: Years already designated to other properties
  by the taxpayer or their spouse (s. 54 "principal residence" (c)(ii)(B)).
- `RealPropertyCalculator.RealPropertyRequest.familyUnit`: Other eligible residences of the spousal pair, used by the
  electing calculator to allocate overlap years under `MOST_GAIN_PER_YEAR_FIRST`.
- `RealPropertyCalculator.ResidenceCandidate.propertyId`: Identifier of the other eligible residence in the family unit.
- `RealPropertyCalculator.ResidenceCandidate.acquisitionDate`: Acquisition date of the other eligible residence.
- `RealPropertyCalculator.ResidenceCandidate.eligibleYears`: Taxation years for which the other residence could be
  designated.
- `RealPropertyCalculator.RealPropertyRequest.policy`: Election policies: `principalResidenceDesignation`
  (`MOST_GAIN_PER_YEAR_FIRST` default, or `PROPERTY_SOLD_FIRST`), `capitalCostAllowance` (`IN_FULL` default, or
  `NOT_ELECTED`), and `changeOfUse` (`ELECTED` default, or `NOT_ELECTED`).
