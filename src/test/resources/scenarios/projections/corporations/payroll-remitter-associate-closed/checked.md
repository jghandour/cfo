Checked by hand when added (2026-10-29), against Income Tax Regulations s. 108(1.1) and (1.2) (read at Justice Laws):
the average monthly withholding amount for a year counts what was to be remitted by the employer "and ... by each
corporation associated with the corporation in a taxation year of the employer ending in the second calendar year
following the particular year".

OpCo and ServCo are one declared associated group; ServCo (held by OpCo, $100,000 of cash) closes on 2026-12-31. Each
pays Alex (72 in 2026, so no CPP; EI-exempt) a single $100,000 salary on 2026-12-15, and OpCo ($250,000 of cash) another
on 2028-12-15. No returns, no inflation, no income.

- Each pay withholds W = $21,309.85 of income tax, as corporation-close-remittances worked it (the same pay, 2026's
  tables, and 2028's are 2026's at no inflation): Alex's net pay $78,690.15 each time.
- 2026: the plan's first year, so its own pays stand for 2024's, the group as associated in 2026, when ServCo still has
  a taxation year (it closes on its last day): 2 × W = $42,619.70 over the one month with something to remit, from
  $25,000 and under $100,000, so both remit as threshold 1 (s. 108(1.1)(a)): December 15's by December 25. Nothing is
  owed at the year end; ServCo spends its $100,000 and closes with nothing; OpCo closes 2026 with $150,000.
- 2027: no pay, nothing to remit.
- 2028 reads 2026, the group as associated in 2028: ServCo has no taxation year then, so OpCo's own W over one month,
  $21,309.85, under $25,000: a regular remitter, December 15's due January 15, 2029. OpCo closes 2028 with $150,000 −
  $78,690.15 = $71,309.85, of which $21,309.85 is owed (`payrollRemittancesOwing`), paid in 2029, leaving $50,000.
  Counting ServCo, as before this check, made it threshold 1 again: everything paid in 2028, $50,000 at its end.

Rechecked (2026-10-30), shape only: a corporation that closes has no next year, so its rows from the closing year on
show no next year's business limit (s. 125(5.1) grinds a limit only for a year it has); every other figure is unchanged.

2026-10-30, a subsidiary's losses pass to its parent on a winding-up under s. 88(1) (s. 88(1.1), read at Justice Laws:
"deemed ... to be a non-capital loss ... of the parent" for its years beginning after the winding-up began): ServCo's
$100,000 non-capital loss is OpCo's from 2027, so OpCo carries $200,000 at the end of 2027 and $300,000 from 2028 (was
$100,000 and $200,000), ServCo none. OpCo has no income to take them, so no tax or cash moves.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $42,619.72 (was $42,619.70); 2028 $21,309.86 (was $21,309.85). The return's tax
doesn't move, so what's settled the next spring (refund or balance) moves by the same, with the cash and balances after
it; each pay's figures are checked by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-07, the group's average from the payroll calculator, reworked from s. 108(1.2) before the engine ran: who is
associated in 2028 stays the projection's to say (ServCo, closed, isn't); 2028's request gives 2026 as OpCo's own
remittances by month (`remitted`: December, W) and its associates' together (`associatedRemitted`: none), and the
calculator totals them and counts the months any of them had an amount for: W over one month, under $25,000, a regular
remitter. No figure moves.

Re-checked 2026-11-07, from the Act: The agreement the engine files for a group that gives no percentages now allocates
the whole business limit (the owner, 2026-11-07, docs/model/corporate-tax.md, Conventions): to the largest business
income first, each no more than its own, and what's left to the member with the largest, so Schedule 23's percentages
total 100%. The largest member's T2 lines 410, 426 and 428, Schedule 23's columns 5 and 6 and Schedule 500's business
limit rise by what was left over; no tax moves (the deduction is on the least of the business income and the limit).
Nothing else moved.

Rechecked (2026-11-23), shape only (F54): the closing subsidiary wound up into OpCo under s. 88(1) is now on OpCo's 2026
Schedule 89 Part 2A (s. 87(2)(z.1) through 88(1)(e.2)(iv), its year of receipt), every component nil; no figure moves.
