Checked by hand (2026-10-26), the RRSP room (when RrspRoomBookTest's rules moved here): Alex's 2026 salary is the YAMPE,
with a $5,000 pension adjustment.

- 2026, the plan's first year: no new room.
- 2027's new room is 18% of 2026's earned income less 2026's pension adjustment (s. 146(1) "RRSP deduction limit"): 18%
  (registered/rrsp.json) × $85,000 (the 2026 YAMPE, reference cpp/2026.json) = $15,300, less $5,000: $10,300.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $15,550.59 (was $15,550.58); 2027 $15,842.98 (was $15,843.03). The return's tax
doesn't move, so what's settled the next spring (refund or balance) moves by the same, with the cash and balances after
it; each pay's figures are checked by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

Re-checked 2026-11-13, by hand: a projected year's Ontario amounts are indexed from 2026's before rounding (the Taxation
Act, 2007 s. 23(2) A, "if it had not been rounded to a whole dollar"; tax/personal/2026/on.json's unrounded, each the
Act's amount chained by the stored Ontario CPI), where the engine started from 2026's published ones. In 2027 (2%):
2027's basic personal amount is $12,988.70 × 1.02 = $13,248.47, $13,248 (was $12,989 × 1.02 = $13,248.78, $13,249): a
credit dollar less at 5.05%, so 2027's tax is $0.05 more ($15,843.30) and the estate $0.05 less.
