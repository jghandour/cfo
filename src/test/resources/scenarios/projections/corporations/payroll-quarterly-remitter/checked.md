Checked by hand when added (2026-10-28).

OpCo (Alex's; $100,000 of cash, no income, no returns or inflation) pays Alex a $2,000 salary on the 15th of each month
of 2026 and 2027, EI-exempt; Alex dies in 2028. OpCo opts in to quarterly remitting (`quarterlyRemitter`): Income Tax
Regulations s. 108(1.12) lets it remit quarterly while its average monthly withholding in either of the two calendar
years before is under $3,000 (payroll/remittances.json) and its remittances and returns of the last 12 months were on
time (the opt-in states that).

- Each month it remits Alex's CPP and its own, 5.95% × ($24,000 − $3,500) = $1,219.75 a year each (cpp/2026.json, CRA's
  T4127), and the income tax withheld, $1,292.40 a year (the payroll calculator's): $3,731.90 a year, $310.9917 a month.
  2026 is the plan's first year, so its own average stands for 2024 and 2025: $310.99, under $3,000, so quarterly. 2027
  reads 2026's, the same.
- Quarterly, each quarter's remittance is due the 15th of the month after it: January to March on April 15, ... October
  to December on January 15. So at each year end three months are owed, 3 × $310.9917 = $932.97
  (`payrollRemittancesOwing`), paid on January 15 (2028's withdrawal of $932.97).
- As a regular remitter (the same plan without the opt-in, run to compare), each month's is due the 15th of the next,
  only December's $310.99 owed at the year end. The opt-in keeps October's and November's, 2 × $310.9917 = $621.98, in
  OpCo's cash at the year end: 2026's closing cash $75,713.23 against $75,091.24, 2027's $50,493.48 against $49,871.49
  (both $621.99 apart, from amounts kept to 10 decimals and written to the cent). Nothing else moves: the same pays, the
  same deductions, its net assets (cash less what's owed) and tax the same.

2026-10-30, CPP and EI pay by pay: each employer's pays deduct CPP and EI as T4127 and the CPP Regulations (s. 5(2),
(5)) give them, each to the cent, and the return claims the year's figure (Schedule 8 Part 3), refunding what was
deducted past it (CPP Act s. 8(3), 38(1); T1 line 44800; EI by T2204, line 45000, when more than $1). Worked here by a
script of its own from T4127 and the CPP Regulations, not the engine's output: each $2,000 monthly pay deducts 5.95% ×
($2,000 − $291.66) = $101.65, $1,219.80 a year against 5.95% × ($24,000 − $3,500) = $1,219.75, OpCo's own the same: its
payroll $25,219.80 a year (was $25,219.75), $0.05 refunded to Alex with each return; the shares' value $0.10 lower at
the end (secondaryWill $49,560.40), their tax $2,043.68.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The $2,000 monthly pay, its
payment $1,982.92 after the enhanced CPP (s. 100(3)(e)), is in Schedule I s. 1(e)(ii)'s range with mid-point $1,980:
notional $23,760; s. 117(2)'s $3,326.40 less 14% × ($15,537 + EI $387.288 + base CPP $1,002.87) = $956.5979, ÷ 12 =
$79.70 federal a pay, Ontario's T4127 part $55.93: $135.63 a pay, $1,627.56 a year (was $107.70 and $1,292.40), so the
remittances and the refund move with it. Withheld: 2026 $1,627.56 (was $1,292.40); 2027 $1,627.56 (was $1,292.40). The
return's tax doesn't move, so what's settled the next spring (refund or balance) moves by the same, with the cash and
balances after it; each pay's figures are checked by PayrollModelComparisonTest against the model of ss. 102, 103
and 106.
