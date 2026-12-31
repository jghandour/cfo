Checked by hand when added (2026-10-29), against Income Tax Regulations s. 108(1.1) and (1.2) (read at Justice Laws):
the average monthly withholding amount counts what the employer "and, where the employer is a corporation, ... each
corporation associated with the corporation" was to remit, over the months any of them remitted for.

OpCo and ServCo, in one declared associated group, each pay Alex a $40,000 salary on the 15th of each month of 2026,
EI-exempt; no returns or inflation, $600,000 of cash each, no income. Alex dies in 2027.

- Each remits its year's income tax withheld, $210,692.60 (the payroll calculator's; Alex's return shows the two payers'
  $421,385.20, line 43700), and Alex's CPP and its own, $4,646.45 each (5.95% × ($74,600 − $3,500) = $4,230.45 and
  CPP2's 4% × ($85,000 − $74,600) = $416, both reached early in the year; cpp/2026.json, CRA's T4127): $219,985.50,
  $18,332.13 a month. Alone, that's under $25,000: a regular remitter.
- 2026 is the plan's first year, so its own figures stand for 2024: together the group remitted $439,971.00 over the
  same twelve months, $36,664.25 a month, from $25,000 and under $100,000: both remit as threshold 1 (s. 108(1.1)(a);
  payroll/remittances.json). A pay before the 16th is remitted by the 25th of its month, so December 15's is paid
  December 25 and nothing is owed at the year end: each closes 2026 with $600,000 − $480,000 − $4,646.45 (its CPP) =
  $115,353.55.
- Each alone (the same plan without the group, run to compare) remits by the 15th of the next month: December's
  $18,138.52 (a twelfth of the year's: $17,557.72 withheld, $193.60 of Alex's CPP and $387.20 of the employer's, the
  year's CPP spread over the pays by gross, as docs/model/payroll.md has it) is owed at the year end
  (`payrollRemittancesOwing`) and paid January 15, 2027: 2026's cash $133,492.07, 2027's the same $115,353.55. Nothing
  else moves.

2026-10-29, probate on what CRA owes at the death (Estate Administration Tax Act, 1998 s. 1(1) "value of the estate"):
2027's $46,249.54 of instalments come back on the final return, less the $26,678.80 the shares add to it: $19,570.74
owed to Alex at the death. With the primary will's $441,469.27: $461,040.01, $411,040.01 over $50,000, 412 × $15 =
$6,180 (s. 2(6.1), tax/estate/on.json; was 392 × $15 = $5,880), and `afterTaxEstate` $300 less, $685,567.11. No other
number moved.

2026-10-30, rechecked: F5 (and its split F5A, F5B) and K2's base share of each pay's CPP are to the cent, as a
contribution for the pay period is (T4127, Rounding procedures; its bonus example and T4032-ON's example below the YMPE
round them so). Each employer's year of $40,000 a month, EI-exempt, withholds $210,692.61 (a script of its own from
T4127, pay by pay; was $210,692.60): $421,385.22 together. 2027's instalments and the refund at the death are $0.02 less
($46,249.52, $19,570.72), the primary will's cash $0.02 more ($441,469.29): the probate doesn't move.

2026-10-30, CPP and EI pay by pay: each employer's pays deduct CPP and EI as T4127 and the CPP Regulations (s. 5(2),
(5)) give them, each to the cent, and the return claims the year's figure (Schedule 8 Part 3), refunding what was
deducted past it (CPP Act s. 8(3), 38(1); T1 line 44800; EI by T2204, line 45000, when more than $1). Worked here by a
script of its own from T4127 and the CPP Regulations, not the engine's output: as
explained-payroll-remittance-due-january-10, each employer deducts its own maximum, $4,646.45, and the return refunds
one: $9,292.90 deducted, Alex's chequing $529,321.88 (was $533,968.33), taxOwing $41,603.07, the refund taken off 2027's
settlement.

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
