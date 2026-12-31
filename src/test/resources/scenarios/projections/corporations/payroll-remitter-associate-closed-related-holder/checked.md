Checked by hand when added (2026-10-30), before the engine ran, against ITA s. 88(1) and 251(1), (2) (read at Justice
Laws).

payroll-remitter-associate-closed with ServCo held 90 shares to 10 by OpCo and HoldCo, both Alex's alone (HoldCo has
nothing, in the same declared group). OpCo owns 90% of ServCo's one class, but the other 10% is HoldCo's, related to
OpCo (s. 251(2)(c)(i): both controlled by Alex), so not dealing with it at arm's length (s. 251(1)(a)): ServCo's
winding-up isn't s. 88(1)'s, and s. 108(1.3)(c) deems it associated with no one after its closing. The figures are
payroll-remitter-associate-closed-two-holders':

- 2026: both pays withhold W = $21,309.85, 2 × W over one month, threshold 1, nothing owed at the year end; ServCo
  spends its $100,000 and pays nothing at its closing; OpCo closes 2026 with $150,000.
- 2028 reads 2026: ServCo has no taxation year then and isn't deemed associated, so OpCo's own W over one month, under
  $25,000: a regular remitter, December 15's due January 15, 2029. OpCo closes 2028 with $71,309.85, of which $21,309.85
  is owed, paid in 2029, leaving $50,000.

2026-10-30, ServCo's losses carried forward (read at Justice Laws): s. 88(1.1) and (1.2) pass a subsidiary's non-capital
and net capital losses to its parent only where "all the shares of the subsidiary that were not owned by the parent
immediately before the winding-up were owned at that time by a person or persons with whom the parent was dealing at
arm's length", s. 88(1)'s condition. HoldCo, holding the other 10%, is related to OpCo, so they don't pass: ServCo's
$100,000 non-capital loss isn't OpCo's, which carries only its own ($100,000 at the end of 2026 and 2027, $200,000 from
2028); ServCo's row keeps its own. No figure moves.

2026-10-30, after the rebase on main: `engine.tables` lists Ontario's holidays file (holidays/on.json), which the
Employer Health Tax's days read since main added it; no other value moves (checked field by field).

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $42,619.72 (was $42,619.70); 2028 $21,309.86 (was $21,309.85). The return's tax
doesn't move, so what's settled the next spring (refund or balance) moves by the same, with the cash and balances after
it; each pay's figures are checked by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-07, the group's average from the payroll calculator, reworked from s. 108(1.2) before the engine ran: 2028's
request gives 2026 as OpCo's own remittances by month (`remitted`: December, W) and its associates' together
(`associatedRemitted`: HoldCo's, nothing; ServCo, neither associated nor deemed so, left out by the projection), and the
calculator's average is W over one month: a regular remitter, as worked. No figure moves.

Re-checked 2026-11-07, from the Act: The agreement the engine files for a group that gives no percentages now allocates
the whole business limit (the owner, 2026-11-07, docs/model/corporate-tax.md, Conventions): to the largest business
income first, each no more than its own, and what's left to the member with the largest, so Schedule 23's percentages
total 100%. The largest member's T2 lines 410, 426 and 428, Schedule 23's columns 5 and 6 and Schedule 500's business
limit rise by what was left over; no tax moves (the deduction is on the least of the business income and the limit).
Nothing else moved.
