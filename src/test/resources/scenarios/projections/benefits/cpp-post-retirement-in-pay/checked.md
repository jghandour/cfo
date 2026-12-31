Checked by hand when added (2026-10-30), against the CPP Act s. 59.1 (a post-retirement benefit is paid for life), s.
45(2) and CPP Regulations s. 62 (indexed each January by the Pension Indexes' ratio to three decimals, the amount to the
cent), the plan's inflation standing in for the Pension Index (docs/model/conventions.md).

Alex, born January 1, 1956, has had CPP since February 2021 ($6,000 a year in 2026, Service Canada's estimate at 65) and
post-retirement benefits in pay of $1,200 a year at the start (`postRetirementBenefitsInPay`); 2% inflation, no other
income; dies at the end of 2027.

- 2026: the pension $500 a month and the benefits $100, $6,000 and $1,200: $7,200, no tax (under the basic personal
  amount).
- 2027: the ratio 1.020, each to the cent: $510 and $102 a month, $6,120 and $1,224: $7,344, no tax.
- July 2027's sales tax credits on 2026's $7,200: the groceries and essentials benefit's $445 a year (its 2026 amounts,
  unindexed for that benefit year; under the single supplement's $11,564), $111.25 in July and October, $222.50;
  Ontario's $378 grown 2% to $386 (to the dollar), under $500 so one payment in July: $608.50.
- Chequing: $1,000 + $7,200 = $8,200; 2027 + $7,344 + $608.50 = $16,152.50, the estate (real: ÷ 1.02, $15,835.78). No
  estate administration tax under $50,000.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p1.nominal.cpp.retirement`
6120 -> 6162; `years[year=2027].household.governmentPensions.p1.nominal.cpp.postRetirement` 1224 -> 1232.4;
`years[year=2027].household.governmentPensions.p1.nominal.cpp.total` 7344 -> 7394.4.
