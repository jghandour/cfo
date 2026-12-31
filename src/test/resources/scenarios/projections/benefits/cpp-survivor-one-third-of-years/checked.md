Checked by hand when added (2026-10-30), worked before the engine was run on it.

Alex (born January 15, 2000) earned above the YMPE in 2019, 2020 and 2021 and nothing else, and dies on December 31,
2026 at 26, before his CPP starts (65 by default). Sam, his spouse (born June 15, 2000), has no CPP of her own and dies
at the end of 2027. No inflation, wage growth or returns.

The minimum qualifying period (CPP Act s. 44(1)(c), (d), (3); `cpp/retirement-pension.json`'s
`survivorQualifyingPeriod`): the contributory period (s. 49(b)) runs from February 2018 (the month after 18) to December
2026, the month of death: 9 calendar years. Base contributions in 3 of them, fewer than ten, but at least three and a
third of the nine (3 × 3 = 9): he qualifies, by s. 44(3)(a) alone.

His retirement pension for the survivor's (s. 49(b), 58(3.3)(b), 48(2)(a); as in cpp-survivor-before-pension):
- Base: 107 months (11 in 2018, 12 in each of 2019-2026), 36 at the YMPE. No months after 65; the 17% drop-out of 107,
  18.19, is 19 months (leaving 88, at least 36): 36 / 88. MPEA 2026 $69,180; 25% × $69,180 × 36/88 / 12 = $589.60.
- First additional (s. 48.1, 51(1.1)): the months' ratios phased in, 12 × (0.15 + 0.30 + 0.50) = 11.4, over 480; 8.33% ×
  $69,180 × 11.4/480 / 12 = $11.41. No second additional (no earnings from 2024).
- Sam is under 65 (s. 58(1)): $238.17 + 37.5% × ($589.60 + $11.41) = $463.55 a month from January 2027, $5,562.60 in
  2027, and the $2,500 death benefit with the first payment.

2026: no income; Alex's estate pays $750 Estate Administration Tax on the $100,000 chequing account ($15 a $1,000 or
part over $50,000), $99,250 to Sam. 2027: Sam's $8,062.60 is under her basic personal amounts (no tax, no health
premium); the sales tax credits of her 2026 return (no income) are $222.50 + $378 = $600.50 as in the other survivor
scenarios. The account $99,250 + $5,562.60 + $2,500 + $600.50 = $107,913.10; her estate's probate 58 × $15 = $870,
$107,043.10 to heirs.

2026-10-30, rechecked by hand: s. 48(4) deducts only where "the number of months remaining ... exceeds one hundred and
twenty", and a survivor's average is over the months "or by thirty-six, whichever is greater" (s. 57(3); 36 is s.
48(2)(a)(ii)'s floor for the child-rearing deduction alone). 107 months don't exceed 120, so none drop out: 36 / 107,
and the base is 25% × $69,180 × 36/107 / 12 = $484.91 (the 19 months dropped before gave $589.60). The first additional
stays $11.41. Sam's survivor's pension is $238.17 + 37.5% × ($484.91 + $11.41) = $424.29 a month, $5,091.48 in 2027; her
$7,591.48 is still under her basic personal amounts. The account is $99,250 + $5,091.48 + $2,500 + $600.50 =
$107,441.98; probate 58 × $15 = $870, $106,571.98 to heirs. The model's comparison of the survivor's basis
(CppModelComparisonTest) covers the rule.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p2.nominal.cpp.survivor`
5091.48 -> 5229; `years[year=2027].household.taxes.p2.nominal.taxableIncome` 7591.48 -> 7729.
