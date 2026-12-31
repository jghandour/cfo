Checked by hand when added (2026-10-24).

OpCo pays Alex and Sam a salary on December 15, 2026 (both EI-exempt, retiring January 1, 2027), each following a target
rather than its amount: Alex the most RRSP room, Sam the YMPE.

- Alex: next year's RRSP dollar limit ÷ the 18% earned-income rate (reference registered/rrsp.json: 2027 $35,390):
  $196,611.11, which gives the full $35,390 of 2027 room.
- Sam: the 2026 YMPE (reference cpp/2026.json): $74,600.
- OpCo's own CPP (cpp/2026.json's rates, basic exemption and YAMPE; CPP s. 9): Alex's 5.95% × ($74,600 − $3,500) =
  $4,230.45 plus the second tier's 4% × ($85,000 − $74,600) = $416, Sam's $4,230.45: $8,876.90; its payroll
  $196,611.11 + $74,600 + $8,876.90 = $280,088.01, under the Employer Health Tax exemption ($1,000,000, Employer Health
  Tax Act s. 2.1(2); payroll/payroll-tax/on.json).

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $74,366.58 (was $74,366.24). The return's tax doesn't move, so what's settled the
next spring (refund or balance) moves by the same, with the cash and balances after it; each pay's figures are checked
by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-07, rechecked (Income Tax Regulations s. 108(1), (1.1), (1.2); T4001): the plan's first year no longer stands
its own pays in for the second calendar year back. 2026 reads 2024's average monthly withholding, which the plan doesn't
give (`remittedBefore`), so OpCo remits under s. 108(1), by the 15th of the next month, where its own pays had made it a
threshold 1 remitter: December's $92,120.38 is due January 15, 2027, owed at 2026's end (`payrollRemittancesOwing`) and
held in cash until then ($212,032.37, was $119,911.99; withdrawals $187,967.63, was $280,088.01), and paid in 2027,
which closes as before ($119,911.99). Nothing else moves.
