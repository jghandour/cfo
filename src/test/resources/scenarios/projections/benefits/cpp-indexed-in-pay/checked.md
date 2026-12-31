Checked by hand (2026-11-01), the scenario review: a CPP pension in pay raised each January by a ratio that has a fourth
decimal.

Sam (born March 10, 1955) has had the CPP since 2020; Service Canada's estimate is $12,000 a year in 2026's dollars,
$1,000.00 a month. Plan inflation 2.34%; Sam dies December 31, 2029.

- CPP Act s. 45(2) and Regulations s. 62: each January last year's monthly amount × the ratio of the Pension Indexes,
  the ratio to three decimals and the amount to the cent. The years after the published ratios
  (reference/cpp/retirement-pension.json's `pensionIndexRatios`, to 2026) follow the plan's prices, so each ratio is
  1.0234, taken as 1.023.
- 2026: $1,000.00 × 12 = $12,000.
- 2027: $1,000.00 × 1.023 = $1,023.00, $12,276 (not $12,280.80 at 1.0234); real $12,276 ÷ 1.0234 = $11,995.31.
- 2028: $1,023.00 × 1.023 = $1,046.529, $1,046.53, $12,558.36.
- 2029: $1,046.53 × 1.023 = $1,070.600, $1,070.60, $12,847.20.

No tax: each year's income is under the basic personal amount. The sales tax credits and the chequing they reach are
regression values, not checked here (SalesTaxCreditModelComparisonTest checks the credits).

2026-11-11, probate's return date (checked by hand from the law): the 180 days after the certificate issued on the
death's December 31 (O. Reg. 310/14 s. 3(1)) end on Saturday, June 29, 2030, a day the Ministry of Finance, which
receives the return (s. 2), isn't open (9955E: "Monday to Friday"); the limit runs to the next day it is (Legislation
Act, 2006 s. 89(2)): Sunday, June 30, is a holiday (Legislation Act, 2006 s. 88(2) 1) and Monday, July 1, Canada Day (s.
88(2) 6), so the next day the Ministry is open, and neither, is the Tuesday: `probateReturnDue` Tuesday, July 2, 2030
(was the Saturday). No other number moved.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p1.nominal.cpp.retirement`
12276 -> 12324; `years[year=2027].household.governmentPensions.p1.real.cpp.retirement` 11995.31 -> 12042.21;
`years[year=2028].household.governmentPensions.p1.nominal.cpp.retirement` 12558.36 -> 12607.44;
`years[year=2029].household.governmentPensions.p1.nominal.cpp.retirement` 12847.2 -> 12897.36.
