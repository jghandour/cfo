Checked by hand (2026-11-01), a new quick method election's threshold period (Streamlined Accounting (GST/HST)
Regulations s. 15(3)(a), (b), 16(1), (2)(c), 17(1), read at the source; Ontario's services rate 8.8% and the 1% credit,
`tax/hst/on.json`; HST 13%, ETA s. 165(1), (2)). HoldCo's business has $320,000 of services sales before HST in 2026,
growing 12.5% a year with its income ($360,000 in 2027, $405,000 in 2028, $455,625 in 2029), on the regular method, then
the quick method from 2028; quarterly filer (no annual period in the plan); no running costs. Alex lives to 2030.

- 2026, 2027: the regular method, no HST kept.
- 2028: no election was in effect at the year's start (2027 was on the regular method), so the election takes effect on
  its first day as a new one, whose threshold period may be either four fiscal quarters ending in the last two before it
  (s. 15(3)(a)): 2027's four, revenue with HST $360,000 × 1.13 = $406,800, over $400,000; or 2026's fourth and 2027's
  first three, each year taken as even through it, $361,600 ÷ 4 + $406,800 × 3 ÷ 4 = $90,400 + $305,100 = $395,500,
  under it. Either will do: allowed all year. Collected 13% × $405,000 = $52,650.00; remitted 8.8% × $457,650 =
  $40,273.20 less $300: kept $52,650.00 − $40,273.20 + $300 = $12,676.80. Tested on 2027 alone, as the projection did
  before, it would have been refused (no HST kept, the HST_QUICK_METHOD_INELIGIBLE warning).
- 2029: the election is in effect at the start (it applied all of 2028 and nothing ended it), so its threshold period is
  2028 (s. 15(3)(b)): $457,650, over $400,000, which ends it at the end of the first fiscal quarter that includes a
  reporting period, the first (s. 16(2)(c), quarterly). That quarter: sales $455,625 ÷ 4 = $113,906.25, collected 13% =
  $14,807.81; revenue with HST $128,714.06, remitted 8.8% = $11,326.84, less the $300 credit; kept $14,807.81 −
  $11,326.84 + $300 = $3,780.97.
- 2030: the election ended in 2029, so it's made again as a new one: 2029's revenue with HST $514,856.25, or 2028's last
  quarter and 2029's first three, $457,650 ÷ 4 + $514,856.25 × 3 ÷ 4 = $500,554.69: both over $400,000, refused; no HST
  kept, the HST_QUICK_METHOD_INELIGIBLE warning.

Every other figure follows from the HST kept, which is business income in its year.
