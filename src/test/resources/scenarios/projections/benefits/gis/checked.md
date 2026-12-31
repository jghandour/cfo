Checked by hand (2026-11-01), the scenario review: a single pensioner's GIS on CPP income, from the OAS Act s. 12, 12.1
and the quarters as gis-oas-starts-mid-year's 2026-11-01 note adjusts them.

Alex (born January 1, 1956), single, with $6,000 a year of CPP (Service Canada's estimate, at 65) and a full OAS
pension, no other income, no inflation; dies December 31, 2028.

- OAS: 2026 3 × ($742.31 + $743.05 + $751.97 + $762.50) = $8,999.49; 2027 3 × $764.03 + 9 × $764.79 = $9,175.20; 2028
  $9,177.48 (gis-oas-starts-mid-year).
- GIS: 2026 and January to June 2027 none (base years before the projection). From July 2027, on 2026's income (the CPP,
  $6,000; the OAS isn't income for it): the single base, October 2026's $962.49 (rrif-minimum-gis-income) × 1.002 in
  January 2027 = $964.41, × 1.001 in April = $965.37, less $1 for each $2 of income: $6,000 / 2 / 12 = $250: $715.37.
  The top-up, October 2026's $176.41 ($173.97 × 1.014) to $176.76 and $176.94, less 25% of the income over $2,000:
  $4,000 / 4 / 12 = $83.33, $83: $93.94.
  - 2027: 6 × $715.37 = $4,292.22 base, 6 × $93.94 = $563.64 top-up.
  - 2028 (2027's income the same): 12 × each, $8,584.44 and $1,127.28.
- No GAINS: the income is past it. No tax (the GIS is deducted at line 25000; taxable income under the basic personal
  amount).

The sales tax credits and the chequing and estate they reach are regression values, not checked here.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p1.nominal.oas.gross`
9175.2 -> 9186.6; `years[year=2027].household.governmentPensions.p1.nominal.gis.base` 4292.22 -> 4298.04;
`years[year=2027].household.governmentPensions.p1.nominal.gis.topUp` 563.64 -> 564.72;
`years[year=2028].household.governmentPensions.p1.nominal.oas.gross` 9177.48 -> 9186.6;
`years[year=2028].household.governmentPensions.p1.nominal.gis.base` 8584.44 -> 8560.08;
`years[year=2028].household.governmentPensions.p1.nominal.gis.topUp` 1127.28 -> 1111.44.
