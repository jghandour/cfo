Checked by hand when added (2026-10-30), before the engine ran, against ITA s. 88(1), 251(1), (2) and 248(1) "common-law
partner" and Income Tax Regulations s. 108(1.3)(c) (read at Justice Laws).

payroll-remitter-associate-closed with ServCo held 90 shares to 10 by OpCo (Alex's) and SamCo (Sam's, nothing in it, no
declared group). Alex and Sam lived common-law from 2010 until 2020: no longer common-law partners (s. 248(1): the
partnership ends once they've lived apart 90 days), not married and not connected by blood or adoption, so not related
(s. 251(2)(a), (6)); OpCo, controlled by Alex alone, and SamCo, by Sam alone, aren't related either (s. 251(2)(c)(i),
(ii): different people, not related). Whether unrelated persons deal at arm's length is a question of fact (s.
251(1)(c)), which the plan doesn't hold: taken as they do. So OpCo owns "not less than 90% of the issued shares of each
class" (exactly 90%) and every other share is owned by a person it deals with at arm's length: ServCo's winding-up on
2026-12-31 is s. 88(1)'s, and s. 108(1.3)(c) deems ServCo associated with OpCo in OpCo's taxation years ending in 2026,
2027 and 2028.

- Each pay withholds W = $21,309.85 (payroll-remitter-associate-closed). 2026: OpCo and ServCo, one declared group, 2 ×
  W = $42,619.70 over one month, threshold 1, nothing owed at the year end; ServCo spends its $100,000 and pays its
  holders nothing at its closing; OpCo closes 2026 with $150,000.
- 2028 reads 2026 with ServCo deemed associated: 2 × W over one month, threshold 1, December 15's paid by December 25.
  OpCo closes 2028 with $150,000 − $100,000 = $50,000 and nothing owed, as payroll-remitter-associate-closed. Before
  this check (one plan corporation holding every share) it wasn't s. 88(1)'s: a regular remitter, $71,309.85 at the year
  end with $21,309.85 owed, as payroll-remitter-associate-closed-two-holders.
- SamCo has nothing and does nothing. Sam (72 in 2026, no income, no pension entered) pays no tax.
- Sam, single with no income, gets the sales tax credits (benefits/credit/2026): the Canada Groceries and Essentials
  Benefit's $445 a year (no single supplement on nil income), $111.25 a quarter, and the Ontario sales tax credit's $378
  (under the $29,047 threshold), one July payment as it's under $500. The benefit year from July 2026 reads 2025, before
  the plan, so nothing until July 2027: 2027 $222.50 + $378 = $600.50, 2028 and 2029 $445 + $378 = $823 each; $2,246.50
  in all, into the household's cash-flow account (Alex's chequing).
- The household's figures are payroll-remitter-associate-closed's with them: Alex's estate's primary will $215,164.91
  + $2,246.50 = $217,411.41, probate 1.5% × $168,000 = $2,520 (was $2,490), to heirs $264,591.41. Sam's own death leaves
    nothing (SamCo's shares worth nothing).

2026-10-30, after main's s. 88(1.1) loss passing (read at Justice Laws: the subsidiary's non-capital loss is "deemed ...
to be a non-capital loss ... of the parent" for its years beginning after the winding-up began, where s. 88(1) applied,
all of it, not the parent's 90%): ServCo's winding-up is s. 88(1)'s here, so its $100,000 non-capital loss (its 2026
salary) is OpCo's from 2027, as in payroll-remitter-associate-closed: OpCo carries $200,000 at the end of 2027 and
$300,000 from 2028 (was $100,000 and $200,000), ServCo none. OpCo has no income to take them, so no tax or cash moves.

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
(`associatedRemitted`: December, ServCo's W, deemed associated by s. 108(1.3)(c)), and the calculator totals them and
counts the months any of them had an amount for: 2 × W over one month, threshold 1, as worked. No figure moves.

Association (2026-11-07): Association is derived from the holdings since 2026-11-07, so the plan no longer warns that
SamCo holds ServCo without a declared group: p2 controls SamCo, p1 ServCo (through OpCo), and neither owns a quarter of
a class of the other's (s. 256(1)(c)), so they aren't associated, as before. Nothing else moves.

Re-checked 2026-11-07, from the Act: The agreement the engine files for a group that gives no percentages now allocates
the whole business limit (the owner, 2026-11-07, docs/model/corporate-tax.md, Conventions): to the largest business
income first, each no more than its own, and what's left to the member with the largest, so Schedule 23's percentages
total 100%. The largest member's T2 lines 410, 426 and 428, Schedule 23's columns 5 and 6 and Schedule 500's business
limit rise by what was left over; no tax moves (the deduction is on the least of the business income and the limit).
Nothing else moved.

Rechecked (2026-11-23), shape only (F54): the closing subsidiary wound up into OpCo under s. 88(1) is now on OpCo's 2026
Schedule 89 Part 2A (s. 87(2)(z.1) through 88(1)(e.2)(iv), its year of receipt), every component nil; no figure moves.
