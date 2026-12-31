Checked by hand when added (2026-10-24).

OpCo (Alex's; no cash at the start, $100,000 a year of active business income from 2027, accrued at each month end) owes
Alex a $2,000 salary on the 15th of each month from December 15, 2026; EI-exempt; no returns or inflation; Alex dies
in 2028. A salary not paid when due is owed and asked again with the next pay; it's the employee's income when received
(ITA s. 5), and the corporation's deduction in the year it was earned if paid within 180 days of that year's end, else
when paid (s. 78(4)).

- 2026: OpCo has nothing on December 15: $2,000 owed at the year end (SALARY_NOT_PAID $2,000), and as it's paid by June
  29, 2027, deducted in 2026: a $2,000 non-capital loss. Alex receives nothing.
- 2027: January 15 still finds nothing (the income comes at January 31): $4,000 owed (SALARY_NOT_PAID $2,000). On
  February 15 OpCo pays $6,000, February's pay and both arrears, and every pay after. Alex's 2027 salary is $26,000;
  OpCo's CPP 5.95% × ($26,000 − $3,500) = $1,338.75 (cpp/2026.json's 4.95% + 1% and basic exemption; CPP s. 9), its
  payroll $27,338.75. The 2026 arrears were deducted in 2026, so they come off 2027's: business income $100,000 −
  $27,338.75 + $2,000 = $74,661.25, less the $2,000 loss, $72,661.25 taxable at 11.2% (the corporate tax calculator;
  tax/corporate/2026/federal.json's 38% less the 10% abatement and 19% small business deduction, ITA ss. 123, 124, 125,
  and on.json's 11.5% less its deduction, 2.2% from July 2026): $8,138.05. Nothing owed at the year end.
- 2028: $24,000 of salary, OpCo's CPP 5.95% × ($24,000 − $3,500) = $1,219.75, $74,780.25 taxable, $8,375.39 of tax.

A corporation that misses a salary when due is a corporate shortfall to Optimize (firstCorporateShortfallYear 2026).

2026-10-30, CPP and EI pay by pay: each employer's pays deduct CPP and EI as T4127 and the CPP Regulations (s. 5(2),
(5)) give them, each to the cent, and the return claims the year's figure (Schedule 8 Part 3), refunding what was
deducted past it (CPP Act s. 8(3), 38(1); T1 line 44800; EI by T2204, line 45000, when more than $1). Worked here by a
script of its own from T4127 and the CPP Regulations, not the engine's output. The arrears paid with February 15, 2027's
pay are no pay period's ordinary pay, so they take no share of the basic exemption (CPP Regulations s. 5(3)) and T4127
takes them as a non-periodic payment: that pay deducts 5.95% × ($2,000 − $291.66 + $4,000) = $339.65, the year's other
ten $101.65 each: $1,356.15 against the year's 5.95% × ($26,000 − $3,500) = $1,338.75; OpCo's own the same, its payroll
$27,356.15 (was $27,338.75), business income $74,643.85. $17.40 comes back with 2027's return, and the February pay's
tax by T4127's bonus method for the arrears, $11.60 more withheld in the year (the engine's T4127, not reworked by
hand), with it: 2027's taxOwing −$859.82 (was −$830.82), the chequing $23,162.78; the shares at the end $130,912.57,
their tax $16,933.29.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The $2,000 monthly pay
withholds $79.70 federal by s. 102(1), as payroll-quarterly-remitter's (Schedule I s. 1(e)(ii), mid-point $1,980), with
Ontario's T4127 part: $1,627.56 in 2028's twelve pays (was $1,292.40), and 2027's arrears pays the same way. Withheld:
2027 $2,391.93 (was $2,081.57); 2028 $1,627.56 (was $1,292.40). The return's tax doesn't move, so what's settled the
next spring (refund or balance) moves by the same, with the cash and balances after it; each pay's figures are checked
by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

Re-checked 2026-11-07, from the Act: each year's lastYearBalanceDue is now last year's own balance-due day, the day the
projection already paid last year's balance on (the calculator takes it as the opening's taxOwingDue), where it showed
two months after last year's end, the three months of s. 248(1) "balance-due day" (d)(i) not shown without the year
before's figures. Where last year was within its limit, three months: March 31. No payment and no other figure moved.

2026-11-09, by hand: the Canada workers benefit Alex's final return loses to the shares' deemed gain is owed back. The
2028 settlement refunded line 45300 on the return without the gain: working income $24,000, adjusted net income $24,000
less the enhanced CPP 1% × ($24,000 − $3,500) = $23,795, under $27,392, so B nil; A = min($1,665, 27% × $21,000) =
$1,665 (ITA s. 122.7(2)). The final return with the gain (s. 70(5); in adjusted net income, s. 122.7(1)) has net income
$89,251.28: B = 15% × ($89,251.28 − $27,392) = $9,278.89 > A, so none. The final return's balance owing, 2028's
taxOwing, is $16,933.29 (sharesFinalReturnTax) + $1,665.00 = $18,598.29; the household's net worth $49,980.32 −
$1,665.00 = $48,315.32 (the estate owes it), and afterTaxEstate and toHeirs $163,959.59 − $1,665.00 = $162,294.59.
sharesFinalReturnTax stays the tax.

2026-11-10, arrears are the pay's `arrears`, not a bonus (Income Tax Regulations s. 103 reaches only "a payment in
respect of a bonus or retroactive increase in remuneration"; s. 102(1) takes the period's remuneration, the arrears with
it; PayrollModelComparisonTest): February 15, 2027's pay is $6,000 for one period, with its one share of the basic
exemption. CPP by hand from the Regulations (s. 5(2), (5)): 5.95% x ($6,000 - $291.66) = $339.65, as before, so the CPP,
OpCo's CPP and the return's CPP refund don't move. The federal and Ontario tax withheld on that pay is now the
calculator's for the period's total, as the payroll model works it from the law (PayrollModelComparisonTest) (this pay's
figure was run by the engine, not worked again by hand): $10.90 less withheld in 2027, $2,381.03 (was $2,391.93); the
return's tax doesn't move, so 2027's taxOwing is -$2,824.27 (was -$2,835.17), 2028's refund $10.90 smaller, and the cash
and estate after them by the same.
