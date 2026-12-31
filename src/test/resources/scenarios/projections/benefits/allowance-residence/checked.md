Checked by hand when added (2026-10-26), against the OAS Act ss. 19(1), 21(1) (ten years' residence in Canada after 18)
and gis-allowance (the same plan, Sam's residence full).

Alex (65 in June 2026, a full OAS pension, no other income) dies at the end of 2027; Sam (born January 1, 1965, no
income) will have 12 years of residence at 65, so 9 at 62 and 10 at 63, living in Canada in the plan; no inflation.

- 2027: Sam is 62, 9 years: no Allowance (gis-allowance pays $8,688.36 from July). Alex's GIS takes the rate for a
  spouse without a pension (s. 12(6)(b)) on no income (`oas/2026.json`): the base $963 and the top-up $175.90 a month,
  $5,778 and $1,055.40 for July to December (gis-allowance: the Allowance rate, $3,816 and $297.36). GAINS, the spouse
  with no OAS pension, GIS or Allowance (Ontario Act s. 2(4)(c)): $92 a month (`benefits/gis-supplement/2026/on.json`),
  $552.
- 2028: Sam is 63 from January, 10 years, and widowed: the Allowance for the Survivor on no income (`oas/2026.json`),
  $1,726.18 a month, $20,714.16 (as gis-allowance). 2029 the same; Sam dies at its end.

2026-11-06, reworked by hand: the Allowance for the Survivor's approval, which the plan leaves out (no period abroad),
is effective the day Sam became entitled (OAS Regulations s. 12(3)(b)), and payment starts the month after (Act s.
23(1)), where the calculator had tested the residence at each month paid and paid from the month it reached ten years.
Sam became a survivor at Alex's death on December 31, 2027, and was 60 in 2025; s. 21(1)(b) asks ten years' residence
"prior to the day on which their application is approved", which Sam's 12 at 65 (January 1, 2030) reach on January 1,
2028: approved that day, paid from February 2028. 2028's Allowance for the Survivor is 11 months of $1,731.36,
$19,044.96 (was 12, $20,776.32), Sam's net income and the supplements' deduction the same, taxable income nil as before.
The GST/HST credit's single supplement phases in at 2% of net income over its threshold (ITA s. 122.5(3) A(f)), so the
2028 base year's $1,731.36 less pays 2% × $1,731.36 = $34.63 a year less, $17.31 for July to December 2029
(groceriesAndEssentials $519.81, was $537.12; Sam's 2029 credits $708.81). Sam's estate $62,439.92 (was $64,188.59,
$1,748.67 less), its probate $195 (13 × $15 over $50,000; was $225).

2026-11-11, probate's return date (checked by hand from the law): the 180 days after the certificate issued on the
death's December 31 (O. Reg. 310/14 s. 3(1)) end on Saturday, June 29, 2030, a day the Ministry of Finance, which
receives the return (s. 2), isn't open (9955E: "Monday to Friday"); the limit runs to the next day it is (Legislation
Act, 2006 s. 89(2)): Sunday, June 30, is a holiday (Legislation Act, 2006 s. 88(2) 1) and Monday, July 1, Canada Day (s.
88(2) 6), so the next day the Ministry is open, and neither, is the Tuesday: `probateReturnDue` Tuesday, July 2, 2030
(was the Saturday). No other number moved.

Updated for 2027 reference data (2026-12-21): `years[year=2028].household.governmentPensions.p2.nominal.allowance`
19044.96 -> 19063.99; `years[year=2029].household.governmentPensions.p2.nominal.allowance` 20776.32 -> 20797.08.
