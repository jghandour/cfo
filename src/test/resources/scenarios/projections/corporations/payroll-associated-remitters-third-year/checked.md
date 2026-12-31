# An associated group's average two years on

Checked by hand when added (2026-11-07), against Income Tax Regulations s. 108(1), (1.1) and (1.2) (stored in
src/test/resources/law), before the engine ran: the average monthly withholding amount for a year counts what was to be
remitted by the employer "and ... by each corporation associated with the corporation in a taxation year of the employer
ending in the second calendar year following the particular year", over the months any of them remitted for.

OpCo and ServCo are one declared associated group, neither closing; ServCo is held by OpCo. Each pays Alex (72 in 2026,
so no CPP; EI-exempt) a single $100,000 salary on 2026-12-15, and OpCo ($250,000 of cash; ServCo $100,000) another on
2028-12-15. No returns, no inflation, no income, and no remittances given for the years before the plan
(`remittedBefore`).

- Each pay withholds W = $21,309.86 of income tax, as corporation-close-remittances works it (with its later checks; the
  same pay, 2026's tables, and 2028's are 2026's at no inflation); nothing else is remitted (no CPP, no EI): Alex's net
  pay $78,690.14.
- 2026: its second and first calendar years before, 2024 and 2025, have no amounts given, so no average (s. 108(1.2)):
  each remits under s. 108(1), by the 15th of the next month. December 15's W is due January 15, 2027: owed at 2026's
  end (`payrollRemittancesOwing` $21,309.86 each), OpCo's cash $250,000 − $78,690.14 = $171,309.86, ServCo's $100,000 −
  $78,690.14 = $21,309.86.
- 2027: no pay. January 15's remittances leave OpCo $150,000 and ServCo nothing.
- 2028 reads 2026, the group as associated in 2028, when both have a taxation year: 2 × W = $42,619.72 over the one
  month with something to remit, from $25,000 and under $100,000, so OpCo remits as threshold 1 (s. 108(1.1)(a)):
  December 15's by December 25, Christmas Day, so Tuesday December 26 (Interpretation Act ss. 26, 35(1)). Paid in 2028:
  nothing owed at its end, OpCo's cash $150,000 − $78,690.14 − $21,309.86 = $50,000. OpCo's own W alone, $21,309.86,
  would have made it a regular remitter, its remittance owed into 2029.

The check was worked before the engine ran with W at $21,309.85, corporation-close-remittances' first figure; that
scenario's 2026-11-01 recheck (Income Tax Regulations s. 106(1)) makes it $21,309.86, which the figures above take.

2026-11-07, the group's average from the payroll calculator, reworked from s. 108(1.2) before the engine ran: who is
associated in 2028 stays the projection's to say (both); 2028's request gives 2026 as OpCo's own remittances by month
(`remitted`: December, W) and ServCo's as its associate's (`associatedRemitted`: December, W), and the calculator totals
them, 2 × W = $42,619.72, over the one month any of them had an amount for: threshold 1, as worked. No figure moves.

Re-checked 2026-11-07, from the Act: The agreement the engine files for a group that gives no percentages now allocates
the whole business limit (the owner, 2026-11-07, docs/model/corporate-tax.md, Conventions): to the largest business
income first, each no more than its own, and what's left to the member with the largest, so Schedule 23's percentages
total 100%. The largest member's T2 lines 410, 426 and 428, Schedule 23's columns 5 and 6 and Schedule 500's business
limit rise by what was left over; no tax moves (the deduction is on the least of the business income and the limit).
Nothing else moved.
