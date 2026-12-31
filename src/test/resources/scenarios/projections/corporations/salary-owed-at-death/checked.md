Checked by hand when added (2026-10-24).

As projections/corporations/salary-not-paid (OpCo's $30,000 against a $60,000 salary on December 15, 2026: $28,408.31
paid, $31,591.69 owed), but Alex dies on December 31, 2026, Sam (Alex's spouse, no income) survives to 2028, and OpCo
earns $100,000 a year from 2027. Salary owed at death is a right or thing: taxed on the final return (ITA s. 70(2)),
without CPP or EI; the estate's claim, which the corporation pays as it can, to the surviving spouse.

- 2026: Alex's final return has $60,000 of employment income ($28,408.31 paid, its CPP $1,232.96 base and $249.08
  enhanced at cpp/2026.json's 4.95% and 1%, CPP s. 8(1), (1.1), and the $31,591.69 owed), $59,750.92 taxable, tax
  $6,038.14 with the spouse amount (the tax calculator, a final return, Sam a spouse with no income). OpCo deducts only
  what it paid ($29,890.35 with its CPP: a loss).
- 2027: OpCo pays Sam the $31,591.69 on December 31 (nothing withheld, no CPP): not Sam's income. Paid more than 180
  days after 2026's end, it's OpCo's 2027 deduction (s. 78(4)): $100,000 − $31,591.69 − the $29,890.35 loss carried =
  $38,517.96 taxable at 11.2% (tax/corporate/2026/federal.json's 9% after the abatement and small business deduction,
  ITA ss. 123, 124, 125; on.json's 2.2% small business rate), $4,314.01.

2026-10-24, later: the rights or things may go on a separate return with its own personal credits (ITA s. 70(2)),
elected when it leaves less tax. Here it does: the final return has the $28,408.31 paid ($28,159.23 taxable, $300, the
Ontario Health Premium (tax/personal/2026/on.json), the credits and the spouse amount taking the rest) and the separate
return the $31,591.69 owed ($300 again, the basic personal and spouse amounts claimed on it too, the tax calculator
both): $600 against $6,038.14 on one return, $5,438.14 less, so elected (rightsOrThingsTax $300 beside the final
return's).

2026-10-29, the OAS recovery tax's cap (ITA s. 180.2(2) A(a)) is every OAS pension, supplement and allowance in income,
not the pension alone. 2028, Sam's final return: net income before the recovery $97,216.14 (the Allowance for the
survivor, $20,714.16, in it); 15% × ($97,216.14 − $95,323) = $283.97 (ITA s. 180.2(2)(b), its threshold indexed:
tax/personal/2026/federal.json's oasRecovery), under the $20,714.16 (was nil: no OAS pension). Net income $96,932.17;
line 25000 is the Allowance less the recovery past the pension (all of it), which s. 60(w) already deducted (s.
248(28)(a); the 5000-D1 chart): $20,430.19; taxable income $76,501.98 and the federal and Ontario tax as before. Tax
$14,460.09 + $283.97 = $14,744.06, the shares' final return tax; after-tax estate $228,057.58. The OAS row shows the
recovery, its net −$283.97. Marginal rate 0.2965 (federal 20.5%, Ontario 9.15%: tax/personal/2026/federal.json and
on.json) + 0.15 = 0.4465; average $14,744.06 / $76,501.98 = 0.192728.

2026-10-29, the recovery tax by benefit: the OAS row's recovery is the tax up to the OAS pension (the 5000-D1 chart for
line 25000 takes it from the pension first), the rest the GIS's and the Allowance's (`supplementsRecovery`), and
`recovery` the two, the return's line 42200. 2028, Sam has no OAS pension, so the OAS row has no recovery (net nil) and
the whole $283.97 is `supplementsRecovery`, under the Allowance's $20,714.16; `recovery` $283.97. The totals the same
(the Allowance $31,071.24). Nothing paid moved.

2026-10-30, a pay in cents (as projections/corporations/salary-not-paid): OpCo pays the cents it can of the salary,
rounded down, $28,408.30 (not the unrounded $28,408.3063), and owes $31,591.70. 2026: its cost $29,890.34 (the loss
carried), Alex's net and taxable income $28,159.22 (CPP's 1% enhanced part $249.08), RRSP room $5,113.49; the final and
separate returns' tax the same ($300 each). 2027: OpCo pays Sam $31,591.70 (its withdrawals $36,815.88, Sam's deposits
$44,209.37), deducts it, and $100,000 − $31,591.70 − $29,890.34 = $38,517.96 is taxed as before ($4,314.01); its active
business income $68,408.30 (and the federal businessLimit shown, the same). The net worth's combined and total a cent
lower (−$5,155.79).

2026-10-30, CPP and EI pay by pay: each employer's pays deduct CPP and EI as T4127 and the CPP Regulations (s. 5(2),
(5)) give them, each to the cent, and the return claims the year's figure (Schedule 8 Part 3), refunding what was
deducted past it (CPP Act s. 8(3), 38(1); T1 line 44800; EI by T2204, line 45000, when more than $1). Worked here by a
script of its own from T4127 and the CPP Regulations, not the engine's output: 2026 as salary-not-paid (the December 31
attempt pays $103.50 of the arrears, its CPP $6.16 each side and $15.53 withheld; deposited $24,747.98, the refund
$1,675.62 with the final return), so $31,488.20 is owed at the death (was $31,591.70), and the figures that follow from
it move by cents to dollars.

2026-10-30, later, the arrears' withholding (Income Tax Regulations s. 103, read at Justice Laws): the flat rate is only
for an employee whose total remuneration from the employer, the payment included, may reasonably be expected not to
exceed $5,000 in the year (s. 103(1)); OpCo's 2026 is $28,511.80. Above it, s. 103(2) withholds s. 102's tax on the
period's regular remuneration plus the payment over the year's pay periods, less s. 102's on the regular remuneration
alone, times the pay periods: December 31's has no regular remuneration and P = 1, so s. 102 on $103.50 a year, under
the basic personal amounts: nil (T4127's bonus method with A of nil gives the same). The $15.53 isn't withheld: 2026's
taxWithheld $2,260.09, the deposit $15.53 more and the final return's refund $15.53 less.

2026-10-30, each jurisdiction's flat rate by its own test (PayrollModelComparisonTest; worked in salary-not-paid):
December 31's arrears have Ontario's 5% withheld, $5.18, the federal part nil. 2026's deposit $24,758.33 (was
$24,763.51), OpCo's remittances owing $5,241.67 (was $5,236.49), and the final return's refund $5.18 more, $1,665.27, so
the estate's primary will $24,758.33.

2026-11-01: engine.tables adds PAYROLL_REMUNERATION_RANGES, the Income Tax Regulations' Schedule I the federal
withholding now reads (ss. 102, 106); no figure moves.

2026-11-07, Ontario's part of a bonus with no regular pay (worked in salary-not-paid from T4127's "If I = 0, use the
most recent I"): December 31's arrears take December 15's pay as their I, so Ontario's part is its bonus method's $4.92,
not the 5%'s $5.18. 2026's deposit $24,758.59 (was $24,758.33), OpCo's remittances owing $5,241.41, taxWithheld
$2,265.01 and the final return's refund $1,665.01, so the estate's primary will $24,758.59; the figures that follow move
by the same $0.26.

Unpaid salaries on Schedule 1 (2026-11-07): the corporate tax calculator works s. 78(4) out, so the statements accrue
each year's salaries and Schedule 1 adds back what is unpaid 180 days after the year end (the first year's $31,488.20,
line 296) and deducts it in the year it is paid (line 396, $31,488.20 in 2027, when OpCo pays it on December 31), to the
same net income each year as before. No tax or other figure moves.

Re-checked 2026-11-07, from the Act: each year's lastYearBalanceDue is now last year's own balance-due day, the day the
projection already paid last year's balance on (the calculator takes it as the opening's taxOwingDue), where it showed
two months after last year's end, the three months of s. 248(1) "balance-due day" (d)(i) not shown without the year
before's figures. Where last year was within its limit, three months: March 31. No payment and no other figure moved.

2026-11-10, no health premium on the separate return (Taxation Act, 2007 s. 24(5): "the combined income of an individual
shall not include income that is reported in a return filed as a result of an election made under subsection 70 (2)"):
the separate return's combined income is nil, so its premium is nil (was $300); its federal and Ontario tax were already
nil (the basic personal and spouse amounts, Ontario's reduction), so it pays nothing (rightsOrThingsTax gone). The final
return still pays its $300 (combined income $28,159.22: 0.06 × $5,000, s. 24(2) para. 2), so $300 against the one
return's tax: still elected. 2026's personal tax $300 (was $600); the $300 stays with the estate (its refund $4,834.01,
the primary will $93,479.78) and the figures after it move by $300. The separate return, by hand: federal 14% ×
$31,488.20 = $4,408.35, under ($16,452 basic + $16,452 spouse) × 14% = $4,606.56 (s. 118.93 doesn't reach s. 118(1), so
both are claimed again in full), so nil; Ontario 5.05% × $31,488.20 = $1,590.15 less ($12,989 + $11,029) × 5.05% =
$1,212.91 leaves $377.24, which the s. 21 reduction of $600 takes to nil; the premium nil. (The reference model's
rights-or-things return claims no spouse amount and no generated case has salary owed with a spouse, so it doesn't check
this one.)

2026-11-10, arrears are the pay's `arrears`, not a bonus (Income Tax Regulations s. 102(1), 103; worked in
salary-not-paid): December 31, 2026's arrears of $104.14 take the period's share of the basic exemption and deduct no
CPP, withhold no tax: salary $28,512.44 (was $28,511.80), CPP deducted $1,482.04 (was $1,488.20), OpCo's payroll
$29,994.48, salariesOwing and the rights or things $31,487.56, net assets -$31,482.04. The figures after them move with
these (the final return's tax on the rights or things, the chequing and the estate: afterTaxEstate $231,076.51, was
$231,066.10), as the tax calculator and the engine have them, not worked again by hand.

2026-11-10, the payment rounds raise a salary's cap as well as lower it (worked in salary-not-paid): OpCo's cash covers
the December 15, 2026 pay of $28,511.79 and its employer CPP, so no arrears are paid with it (were $104.14 beside a pay
of $28,408.30): salary $28,511.79, CPP deducted $1,488.20, owed $31,488.21 (was $31,487.56). The primary will $93,479.78
(was $93,485.94), the secondary will's shares $152,998.48 (was $153,003.95), the separate return's refund $4,847.63 (was
$4,829.09), as the tax calculator and the engine have them, not worked again by hand.

2026-11-11, the tax withheld from the salary owed at the death (worked from the law, the bookkeeping before the engine
ran; the withholding's figure is the payroll calculator's, which its model checks): OpCo's December 31, 2027 payment of
the $31,488.21 to Sam is remuneration paid to a person receiving it (Income Tax Regulations s. 100(1) "remuneration"
(a)(i), "employee"), so OpCo withholds on it (ITA s. 153(1)(a)) as the payroll calculator's pay owed at the death
(`owedAtDeath`: arrears, no TD1, no CPP in a year after the death, which has no contributory months, no EI): $3,129.14.
Sam gets $28,359.07; OpCo remits the $3,129.14 by January 15, 2028 (Reg. s. 108(1), a regular remitter), owing it at
2027's end (`payrollRemittancesOwing` $3,129.14; its cash $71,640.94, was $68,511.80). The amount is remitted "on
account of the payee's tax for the year" (s. 153(1)) and deemed received by "the person to whom the remuneration ... was
paid" (s. 153(3)): Sam, for 2027, so it's credited on Sam's 2027 return (line 43700) though the income is Alex's 2026
(s. 70(2)): Sam's 2027 tax nil, refund $3,129.14 (`taxWithheld`, `taxOwing` −$3,129.14), paid April 30, 2028 (2028's
`taxRefunds`). The household's chequing $68,940.32 at 2027's end (was $72,069.46). The CPP tables are read for 2027
(estimated). Nothing else moved.

2026-11-11, corrected, whose return credits the tax withheld (worked from the law and the stored guidance before the
engine ran on the fix): the reading above, Sam's 2027 return, is withdrawn. T4001 (2025), "Death of an employee",
deducts tax on amounts earned and owed up to the death even if paid the year after and reports them on the deceased
employee's T4 of the year paid; RC4120 (2025) puts only death benefits on a T4A to an heir; T4011 (2023) makes them
employment income of the year of death even if received later and claims the slips' income tax deducted on line 43700 of
the deceased's return (the rights or things return, elected here, taking them). With ITA s. 70(2) and s. 153(1), (3) the
payee is Alex, through the legal representative. So the $3,129.14 OpCo withholds on December 31, 2027 (its remittance
and Sam's $28,359.07 net as above) leaves Sam's 2027 return (line 43700 nil, its balance nil) and is credited on Alex's
2026 rights or things return. The projection worked that return at 2026's end, so the credit is a reassessment in 2027
(the convention, docs/model/payroll.md): Alex's balance at 2027's end −$3,129.14 (the household's `taxOwing` −$3,129.14,
its `reassessedTax` nil: a credit for tax paid, not tax), refunded April 30, 2028 into the household's chequing as
Alex's 2026 refund was (2028's `taxRefunds` $3,129.14, `taxSettled` −$3,129.14). The household's figures are those of
the reading withdrawn: only whose return credits it moved. The engine agreed; the response is unchanged.

2026-11-11, the two entries above corrected: they gave the salary owed as $31,591.70 and Sam's net as $28,462.56, the
figures before 2026-11-10's; the response has $31,488.21 owed (2026-11-10) and $28,359.07 net ($31,488.21 − $3,129.14).
The withholding, the cash and the chequing they give are the response's. The response is unchanged.
