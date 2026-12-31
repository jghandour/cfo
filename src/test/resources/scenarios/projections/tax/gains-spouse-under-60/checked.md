Checked by hand when added (2026-10-26), against the Ontario Guaranteed Annual Income Act s. 2(4)(c) and Ontario's rate
tables.

Alex (70, a full OAS pension of $762.50 a month, a RRIF of $200,000 at no return) and Sam (56, no income); no inflation.
Sam is under 60, so entitled to no GAINS, OAS pension or GIS: GAINS is reduced $0.50 for every full $48 of the couple's
income over 12 × the maximum OAS pension, 12 × $762.50 = $9,150 (benefits/gis-supplement/2026/on.json, its $92 maximum
from Ontario's page; oas/2026.json; Ontario's July 2026 tables: none off until $9,072 of income at their $751.97).

- The RRIF's minimums (registered/rrif-minimum-rates.json): 5% of $200,000 at 70 (1/(90 − 70), Reg. 7308(4)), $10,000 in
  2026; 5.28% of $190,000 at 71 (CRA's prescribed factors), $10,032 in 2027. The GIS counts them (OAS Act s. 2), not the
  OAS.
- July to December 2027, on 2026's $10,000: $850 over $9,150, 17 full $48 steps, $8.50 off $92: $83.50 a month, $501 (on
  half the couple's income at 25% it was none: $92 − $104.17). The GIS, at the rate for a spouse without a pension (OAS
  Act s. 12(6); oas/2026.json): $10,000 ÷ 24 − $764 ÷ 2 = $34.67, rounded down to $2, $34, halved, $17 off $963: $946 a
  month, $5,676.
- 2028: January to June as above, $501; July to December on 2027's $10,032: $882 over, 18 steps, $9 off: $83 a month,
  $498; $999 in all.

2026-10-30: 2026's earlier quarters are paid at their published full pension (OAS Act s. 7(2); reference/oas/2026.json's
earlierQuarters, ESDC's quarterly reports, Table 5): $742.31 January to March, $743.05 April to June, $751.97 July to
September, then October's $762.50: Alex's 2026 OAS is 3 × (742.31 + 743.05 + 751.97 + 762.50) = $8,999.49 (was $9,150),
untaxed either way; the $150.51 less carries to the estate ($80,090.96).

2026-10-30, the adjustment quarters: the full pension after October 2026 is adjusted on the Consumer Price Index as OAS
Act s. 2 and 7(2) take it: each payment quarter's first adjustment quarter is the three months from five months before
it, its index the average to one decimal (Regulations s. 9(2)), over the highest such index before; Statistics Canada's
months to September 2026 (oas/2026.json's consumerPriceIndex), the plan's inflation after. May to July 2026, 169.5, gave
October's $762.50 ($751.97 × 169.5/167.1 to three decimals, 1.014). At no inflation the index stays at September's
170.0: January 2027's August to October average is 169.9, 1.002 × $762.50 = $764.03; April's November to January, 170.0,
1.001 × $764.03 = $764.79, and no later change. A full year: 2027 3 × $764.03 + 9 × $764.79 = $9,175.20 (was $9,150),
2028 on $9,177.48. 2027: Alex's OAS $9,175.20; Sam's transfer from Alex (unused amounts) $25.20 less, $8,452.80, no tax
either way. 2028, Alex's final return: OAS $9,177.48, $27.48 more, so the recovery is $27.48 × 15% = $4.12 more,
$15,251.42 ($9,177.48 on the OAS row, $6,073.94 on the GIS's), net income $23.36 more ($181,747.72), line 25000
$6,638.86; the basic personal and spouse amounts phase out on $23.36 more of net income, $0.49 more each ($1,623 × 23.36
/ 77,042), $0.13 more federal tax as the engine rounds each line to the cent (unrounded, $0.137); tax $65,552.78.
GAINS's reduction (12 × the maximum OAS pension, now $9,177.48): July to December 2028 on 2027's $10,032, $854.52 over,
17 steps of $48, $8.50 off, $83.50 a month: $501 (was $498), 2028 $1,002. The GIS reads its own (October's) pension
amount and doesn't move. Chequing $184,843.59, $51.43 more ($25.20 + $27.48 + $3 − $4.25); Alex's estate $80,146.64.

2026-11-01, GAINS's maximum after the latest published year (July 2026's $92) is s. 1.1 of Ontario's Act on Ontario's
CPI (Statistics Canada v41691919, reference/benefits/gis-supplement/on-consumer-price-index.json), where plan inflation
stood in for it: July 2027's rests on published months alone, the average for October 2025 to September 2026, 168.2,
over October 2024 to September 2025's, 164.775, less one, 0.021 to the thousandth, $92 × 1.021 = $93.93, rounded up to
$94 (s. 1.1(1), (3), (4)); July 2028's on October 2026 to September 2027, each month past September 2026 its 170.3 at no
inflation, 170.3 ÷ 168.2 − 1 = 0.012, $94 × 1.012 = $95.13, $96. At no inflation the engine paid $92 throughout. Each
month's GAINS is $2 more from July 2027 and $4 more from July 2028 (the same reduction off a higher maximum): 2027 $513
(was $501), 2028 $1,038 (was $1,002); the balances and the estate $48 more. The engine block lists Ontario's CPI where a
month of a fiscal year after 2026 read it.

Updated for 2027 reference data (2026-12-21): `years[year=2027].nominal.governmentPensions.oas.gross` 9175.2 -> 9186.6;
`years[year=2028].nominal.governmentPensions.oas.gross` 9177.48 -> 9186.6;
`years[year=2028].nominal.governmentPensions.oas.recovery` 9177.48 -> 9186.6;
`years[year=2027].nominal.governmentPensions.provincialGisSupplement` 513 -> 516;
`years[year=2028].nominal.governmentPensions.provincialGisSupplement` 1038 -> 1035.
