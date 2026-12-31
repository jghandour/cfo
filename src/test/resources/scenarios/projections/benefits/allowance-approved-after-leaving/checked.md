Checked by hand when added (2026-10-30), against the OAS Act s. 19(1)(c), 19(6)(c), 22(5), (7) (read at Justice Laws
2026-10-30) and gis-spouse-denied-allowance (hand-checked: the same plan, Sam born 1964, no OAS input, both dying at the
end of 2027).

Alex (70, a full OAS pension since 2021, no other income) and Sam (born June 1, 1967: 60 in June 2027; a $60,000 salary
in 2026, retired after; 15 years of residence at 65, all had by leaving Canada on February 10, 2028, not living in
Canada after 65); no inflation; both die at the end of 2028.

- 2026 and 2027 are gis-spouse-denied-allowance's: Sam's birth date and OAS input change nothing there (Sam 59 then 60
  pays the same CPP, EI and tax, $5,509.57; Alex's 2026 OAS $8,999.49). July to December 2027 Sam is of the Allowance's
  age, but 2026's couple income ($45,095.25 counted) gives none, so Alex's GIS is at the rate for a spouse without a
  pension (s. 12(6)(b)), $214.49 a month, $1,286.94. The chequing account closes 2027 at $69,612.32.
- The spouse's Allowance is first positive in July 2028, on 2027's income (none but Alex's OAS and GIS, which s. 2
  leaves out). That is its approval, the planner's assumption (docs/model/gis.md): Sam left on February 10 with 15
  years, under 20, so wasn't resident the day before, and s. 19(1)(c) pays nothing on it, whatever the months (s.
  19(6)(c) would also stop it from September, the six months March to August outside, February not counted). Before this
  rule the engine took the approval as July 2027, the first month of age with a pensioner, and paid July and August
  2028, 2 × $1,448.06.
- Alex's GIS, 2028: January to June on 2026's income as in 2027, 6 × $214.49 = $1,286.94; July to December on no income,
  no Allowance payable to Sam at all (none was approved), so s. 12's supplement at the rate for a spouse without a
  pension (s. 12(6)(b)) (allowance-residence, hand-checked): base $962.49 and top-up $176.41 a month, $5,774.94 and
  $1,058.46. Base $7,061.88, top-up $1,058.46, $8,120.34. GAINS (Ontario Act s. 2(4)(c)) none on 2026's income, then $92
  a month (allowance-residence), $552. OAS $9,177.48 (gis-spouse-denied-allowance's 2028 figure).
- Sales tax credits, 2028: January and April on 2026's family net income, $68,434.49 ($59,435 + $8,999.49), none (the
  GST/HST credit's $890 less 5% over $46,432; Ontario's $756 less 4% over $36,309); July and October on 2027's
  $10,462.14: the groceries and essentials benefit $445 + $445 = $890 a year, $222.50 a quarter, $445; Ontario's $378
  each, $756 a year, over $500 so $63 a month from July, $378 (benefits/credit/2026). $823.
- No tax: Alex's taxable income $9,177.48 (the GIS off again at line 25000), Sam none. Chequing $69,612.32 + $9,177.48
  + $8,120.34 + $552 + $823 = $88,285.14, Alex's estate; estate administration tax $15 for each $1,000 or part over
    $50,000: 39 × $15 = $585. Sam's estate holds nothing.

2026-11-06, checked by hand (the review's SHOULD 4), from Ontario's Guaranteed Annual Income Act s. 2(4)(c), 6(4)(a) and
s. 1.1, the cash and estate from the response's other rows. The earlier paragraphs' cash and estate lines ($69,612.32
for 2027, $88,285.14 and $585 for the estate) are stale, moved since by the GIS's quarters, OAS Act s. 14 and this; the
figures as they now stand: Sam's salary is paid to December 31, 2026 (OAS Regulations s. 13(a)(i)), a cessation in the
base calendar year of July 2027 to June 2028, so Sam, a spouse who files a statement of income, may file Ontario's
statement for 2027 (s. 6(4)(a)): Sam's 2027 income as s. 2 counts it, nil, and Alex's nil (OAS only). Sam has no pension
or GIS and no Allowance (none approved), so s. 2(4)(c): nothing off the $94 maximum (s. 1.1, July 2027). Before, on
2026's $45,095.25, none. July 2027 to June 2028, $94 a month: 2027 $564 (was none), 2028 January to June $564 and July
to December, on 2027's own nil income, $96 a month, $576 (as before): 2028 $1,140 (was $576). The chequing account:
2027's deposits $25,389.84 (were $24,825.85), its close $81,729.55; 2028's deposits $31,965.32 (were $31,401.32), its
close and Alex's estate $113,694.87 (was $112,566.88). Estate administration tax: $63,694.88 over $50,000, 64 thousands
or part × $15 = $960 (was $945). Nothing else moved.

Updated for 2027 reference data (2026-12-21): `years[year=2028].household.governmentPensions.p1.nominal.oas.gross`
9177.48 -> 9186.6; `years[year=2028].household.governmentPensions.p1.nominal.provincialGisSupplement` 1140 -> 1134;
`years[year=2028].household.taxes.p1.nominal.taxableIncome` 9177.48 -> 9186.6.
