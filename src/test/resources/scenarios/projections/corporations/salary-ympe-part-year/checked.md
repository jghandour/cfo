Checked by hand when added (2026-10-26): a monthly salary following the YMPE from July 15, 2026, retiring January 1,
2028, no wage growth.

- The YMPE is spread over the year's payments, however many fall in it: 2026's six (July to December) pay $74,600 in all
  ($12,433.33 each), not half; 2027's twelve pay $74,600 too ($6,216.67 each). Income 74,600 both years.
- So CPP and EI are at their maximums both years: CPP (74,600 − 3,500) × 5.95% = $4,230.45 and EI 68,900 × 1.63% =
  $1,123.07, payroll deductions $5,353.52 (cpp/2026.json, ei/2026.json; CPP s. 8(1), (1.1)).
- Tax $12,590.81, the personal tax calculator's for $74,600 of employment income in 2026 at 46
  (tax/personal/2026/federal.json and on.json; 2027 the same files, no inflation).

2026-10-30, rechecked: F5 (and its split F5A, F5B) and K2's base share of each pay's CPP are to the cent, as a
contribution for the pay period is (T4127, Rounding procedures; its bonus example and T4032-ON's example below the YMPE
round them so). The withholding, pay by pay in a script of its own from T4127: 2026's six pays of $12,433.33 $19,717.84
(was $19,717.89), 2027's twelve of $6,216.67 $12,590.28 (was $12,590.29); the return's tax doesn't move, so 2026's
refund is $7,127.04 and 2027's balance $0.52, and the cash follows.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. Within Schedule I's ranges
s. 102(1) withholds more than T4127: the range's mid-point, s. 2's personal-credit mid-point, no Canada employment
amount, five-cent rounding. Withheld: 2026 $19,854.17 (was $19,717.84); 2027 $12,948.96 (was $12,583.08). The return's
tax doesn't move, so what's settled the next spring (refund or balance) moves by the same, with the cash and balances
after it; each pay's figures are checked by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-01: Ontario's part of each pay is its T2 ÷ P to the cent (O. Reg. 138/17 s. 2 takes T4127's determination for
Ontario's tax; with the federal part apart, its deduction for the pay period), not T4127's combined (T1 + T2) ÷ P less
its T1 ÷ P, which could fall a cent as the pay rose. Withheld: 2026 $19,854.22 (was $19,854.17); what's settled the next
year and the cash after it follow by the same cents.

2026-11-15, the pays to the cent (the owner's choice: the last pay takes the remainder; RC4120 reports the amounts paid
"in dollars and cents", so no pay is $12,433.3333). Each pay is the year's figure over the pays rounded down to the cent
(so the remainder is never negative), the last pay what's left. Worked by hand: 2026's six pays share $74,600: $74,600 /
6 = $12,433.3333, so five pays of $12,433.33 ($62,166.65) and the last $74,600.00 - $62,166.65 = $12,433.35; 2027's
twelve: $74,600 / 12 = $6,216.6667, down $6,216.66, eleven of them $68,383.26, and the last $74,600.00 - $68,383.26 =
$6,216.74. The year's pays sum to $74,600, so the income, CPP, EI and the return's tax are as before. Only the
withholding moves, as it is worked on each pay (a function of the pay, in steps of five cents federally and to the cent
for Ontario): 2026 $19,854.22 to $19,854.23 (2027's is back at $12,948.96, the last pay of $6,216.74 making up for the
others' $6,216.66), and what's settled the next spring and the cash follow by the same cent (2026's refund $7,263.42 is
$7,263.43). These new withheld totals are the engine's, the pays above worked before it ran; each pay's withholding is
checked by PayrollModelComparisonTest. The rule itself is worked in YearlyAmountRuleTest (a figure with fractions taken
at the cent first, a single pay, a figure too small for a cent a pay).

2026-11-29, the pays by the running total (the owner: one rule for every payment over time, docs/model/conventions.md,
Splitting an amount at the cent), in place of the last pay taking the remainder. Worked by hand before the engine ran:
each pay is $74,600 × k ÷ 6 at the cent, half up, less the pays before: through the six pays $12,433.33, $24,866.67,
$37,300.00, $49,733.33, $62,166.67, $74,600.00, so the pays $12,433.33, $12,433.34, $12,433.33, $12,433.33, $12,433.34,
$12,433.33; 2027's twelve $6,216.67, $6,216.66, $6,216.67 and so on, three of them $18,650.00. The year's pays still sum
to $74,600, so the income, CPP, EI and the return's tax are as before; only the withholding moves, worked on each pay:
2026 $19,854.23 to $19,854.22 (no pay of $12,433.35 now), 2027 as before, and the refund settled the next spring and the
cash follow by the cent ($7,263.42 to $7,263.41; the chequing account at the end of 2026 $49,392.25 to $49,392.26). The
new withheld total is the engine's, each pay's withholding checked by PayrollModelComparisonTest; the rule's pays are
worked in YearlyAmountRuleTest.
