Checked by hand 2026-11-06, from the law before the engine ran: the child benefits and the sales tax credits of a child
in shared custody, each parent on their own income. Its other figures are regressions.

Alex and Sam, separated since June 2020 (not cohabiting spouses at any time the plan covers), Sam retired from the
start, nothing in their chequing, and Jordan, born May 10, 2016: 10 to 12, the 6-17 amount throughout. Alex is paid
$50,000 of salary on June 1, 2026 (retiring January 1, 2027), so Alex's 2026 net and adjusted income is $50,000 less the
enhanced CPP contribution's deduction (line 22215, ITA s. 60(e)): 1% × ($50,000 − $3,500) = $465, so $49,535. Sam has no
income, and neither has any in 2027. The plan says each is a shared-custody parent of Jordan from January 2027 (ITA s.
122.6), so from then each parent alive is Jordan's eligible individual ((b)(ii)), each paid on their own income: neither
has a cohabiting spouse at a base year's end. Both alive to the end of 2028 (Alex's life expectancy 48 and Sam's 46 both
reached in 2028). Inflation 0, so July 2027's amounts are the 2026 ones (benefits/child/2026, benefits/credit/2026).

Child benefits. 2026: the benefit years' base years (2024 and 2025) are before the projection, none paid.
- Sam, both benefit years on nil income: s. 122.61(1.1), 1/2 × ($6,883 + nil) = $3,441.50 a year, $286.79 a month (over
  $20, no lump sum); Ontario's s. 104(5.1), ($1,760 + nil)/2 = $880 a year. 2027 (July to December) $1,720.75 and
  $440.00; 2028 $3,441.50 and $880.00.
- Alex, July 2027 to June 2028 on 2026's $49,535: A = $6,883 − 7% × ($49,535 − $38,237) = $6,883 − $790.86 = $6,092.14,
  B nil, half $3,046.07 a year, $253.84 a month. Ontario's A = $1,760 − 8% × ($49,535 − $26,865) = $1,760 − $1,813.60,
  nil; B nil; nil. July to December 2028 on 2027's nil income: as Sam's, $3,441.50 and $880 a year.
  - 2027: 6 × $3,046.07 ÷ 12 = $1,523.035, $1,523.04; Ontario's nil.
  - 2028: $1,523.035 + 6 × $3,441.50 ÷ 12 = $1,523.035 + $1,720.75 = $3,243.785, $3,243.79; Ontario's $440.

Sales tax credits, the July 2027 benefit year on 2026's incomes, then July 2028's on nil: $445 an individual, $445 for a
single parent's first child (s. 122.5(3.005)(c): each could claim the eligible dependant for Jordan in 2026, having no
spouse), the single supplement $234 in full with a qualified dependant, else 2% of income over $11,564 to $234 (s.
122.5(3)); 5% of income over $46,432 off. Ontario's $378 a person, 4% of income over $36,309 off with a dependant, over
$29,047 without. Each parent is a shared-custody parent of Jordan at the year's beginning: s. 122.5(3.06) and Ontario's
s. 103.8(4), the average of each credit with Jordan and without.
- Sam, nil: federal ($445 + $445 + $234 + $445) / 2 = $784.50 a year; Ontario's ($756 + $378) / 2 = $567, over $500 so
  paid monthly (s. 103.3(3.0.1)). 2027 $392.25 and $283.50; 2028 $784.50 and $567.
- Alex, $49,535: federal with Jordan $1,124 − 5% × $3,103 = $1,124 − $155.15 = $968.85, without $445 + $234 (2% ×
  $37,971 is over $234) − $155.15 = $523.85; the average $746.35 a year, $373.175 for each half. Ontario's with Jordan
  $756 − 4% × ($49,535 − $36,309) = $756 − $529.04 = $226.96, without $378 − 4% × $20,488, nil; the average $113.48,
  $500 or less, so paid at once in the year's first month (s. 103.3(3.0.1) para. 3). 2027: $373.18 and $113.48; 2028:
  $373.175 (January to June) + $392.25 (July to December, July 2028's year as Sam's) = $765.425, $765.43, and Ontario's
  $283.50 (July 2028's year, $567 monthly).

In the response: `years[1].household.childBenefits` p1 1523.04 and none, p2 1720.75 and 440; `years[2]`'s p1 3243.79 and
440, p2 3441.5 and 880; `salesTaxCredits` p1 373.18 and 113.48, p2 339.5 and 283.5 in 2027; p1 765.43 and 283.5, p2 679
and 567 in 2028. First worked on $50,000, missing the line 22215 deduction the engine's net income showed; reworked on
$49,535 from the provisions, then compared.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.childBenefits.p1.nominal.canadaChildBenefit`
1523.04 -> 1585.18; `years[year=2027].household.childBenefits.p1.nominal.provincialChildBenefit` 0 -> 7.13;
`years[year=2027].household.childBenefits.p2.nominal.canadaChildBenefit` 1720.75 -> 1765.5;
`years[year=2027].household.childBenefits.p2.nominal.provincialChildBenefit` 440 -> 449.25;
`years[year=2028].household.childBenefits.p1.nominal.provincialChildBenefit` 440 -> 456.38;
`years[year=2028].household.childBenefits.p2.nominal.canadaChildBenefit` 3441.5 -> 3531;
`years[year=2028].household.childBenefits.p2.nominal.provincialChildBenefit` 880 -> 898.5.
