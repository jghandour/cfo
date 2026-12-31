Checked by hand when added (2026-10-30), against Income Tax Regulations s. 108(1.1)(a) (read at Justice Laws): a
threshold 1 remitter remits what it withheld "in respect of payments made before the 16th day of the month, on or before
the 25th day of the month", and "in respect of payments made after the 15th day of the month, on or before the 10th day
of the following month".

payroll-associated-remitters with each pay on the 20th instead of the 15th: OpCo and ServCo, in one declared associated
group, each pay Alex a $40,000 salary on the 20th of each month of 2026, EI-exempt; no returns or inflation, $600,000 of
cash each, no income. Alex dies in 2027. Each pay is the same pay as there (the same twelve monthly pays, the same
withholding), so every figure there stands but those the remittance's day moves:

- Both remit as threshold 1, as there (the same twelve months of the same pays). A pay on the 20th is withheld after the
  15th: remitted by the 10th of the next month. January's to November's are remitted in 2026 (February 10 to December
  10, in the trace); December 20's, $18,138.52 (the pay's share of the year's withholding, $210,692.61 ÷ 12 =
  $17,557.72, and of the CPP spread over the pays by gross as the return settles it: Alex's one maximum split between
  the two employers, $4,646.45 ÷ 2 ÷ 12 = $193.60, and OpCo's own maximum, $4,646.45 ÷ 12 = $387.20), is owed at the
  year end: `payrollRemittancesOwing` $18,138.52 each, and each closes 2026 with $600,000 − $484,646.45 (the pay and its
  CPP) + $18,138.52 (not yet remitted) = $133,492.07 of cash, its net assets $133,492.07 − $18,138.52 = $115,353.55.
- 2027: the trace remits each one's $18,138.52 on 2027-01-10 (was January 15 for every remitter type); its cash is
  $115,353.55, as there.
- Nothing else differs from payroll-associated-remitters (no returns, so the day earns nothing): the responses compared
  field by field, the trace aside.

2026-10-30, CPP and EI pay by pay: each employer's pays deduct CPP and EI as T4127 and the CPP Regulations (s. 5(2),
(5)) give them, each to the cent, and the return claims the year's figure (Schedule 8 Part 3), refunding what was
deducted past it (CPP Act s. 8(3), 38(1); T1 line 44800; EI by T2204, line 45000, when more than $1). Worked here by a
script of its own from T4127 and the CPP Regulations, not the engine's output. Each employer deducts Alex's CPP from its
own pays up to the year's maximum, $4,646.45 each, reached by March (January 5.95% × ($40,000 − $291.66) = $2,362.65;
February the rest of the base and first additional, $1,867.80, and 4% × ($80,000 − $74,600) = $216 of the second; March
its last $200), $9,292.90 in all (`payrollDeductions`); the return takes one maximum, $4,646.45, and refunds the other
with the balance (Alex's taxOwing $41,603.07, was $46,249.52; the chequing $529,321.88). December 20's pay deducts no
CPP, and its withholding is its own (T4127 with no F5A, A = $480,000), not the year's average: the year's F5A, $1,127
(F5 = C × 1/5.95 + C2: January $397.08, February $529.92, March $200), took 53.53% (33% federal, 13.16% Ontario with its
56% of surtax) × $1,127 = $603.28 off the year's pays, $50.27 a pay on average, none of it December's: $17,557.72 +
$50.27 = $17,607.99 remitted on 2027-01-10 by each (payrollRemittancesOwing, was $18,138.52 with its CPP shares), each
one's cash $132,961.54.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $421,385.24 (was $421,385.22). The return's tax doesn't move, so what's settled the
next spring (refund or balance) moves by the same, with the cash and balances after it; each pay's figures are checked
by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-01: Ontario's part of each pay is its T2 ÷ P to the cent (O. Reg. 138/17 s. 2 takes T4127's determination for
Ontario's tax; with the federal part apart, its deduction for the pay period), not T4127's combined (T1 + T2) ÷ P less
its T1 ÷ P, which could fall a cent as the pay rose. Withheld: 2026 $421,385.42 (was $421,385.24); what's settled the
next year and the cash after it follow by the same cents.

Re-checked 2026-11-07, from the Act: The agreement the engine files for a group that gives no percentages now allocates
the whole business limit (the owner, 2026-11-07, docs/model/corporate-tax.md, Conventions): to the largest business
income first, each no more than its own, and what's left to the member with the largest, so Schedule 23's percentages
total 100%. The largest member's T2 lines 410, 426 and 428, Schedule 23's columns 5 and 6 and Schedule 500's business
limit rise by what was left over; no tax moves (the deduction is on the least of the business income and the limit).
Nothing else moved.

Re-checked 2026-11-21: the trace's T4 slips gain code 40, `otherTaxableBenefits` (RC4120: the RRSP premiums the employer
pays the plan, and the CPP and EI it paid and could no longer recover), nil here: no figure moves.
