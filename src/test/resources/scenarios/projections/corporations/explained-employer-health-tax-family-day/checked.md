Checked by hand when added (2026-10-30), against Ontario's Legislation Act, 2006 (read through e-Laws' API 2026-10-30):
its Part VI applies to every Act (s. 46); "Time limits that would otherwise expire on a holiday are extended to include
the next day that is not a holiday" (s. 89(1)); Family Day is one of its holidays (s. 88(2) 2.1), "the third Monday in
February" (Employment Standards Act, 2000 s. 1(1) "public holiday").

OpCo pays Alex a single $1,300,000 salary on January 20, 2027 (EI exempt), the only pay of the year; no returns, no
inflation.

Checked by hand: the Employer Health Tax ($5,850), its instalment's day (February 16) and OpCo's payroll
($1,304,646.45), below. Regression only, not worked by hand: everything else (Alex's withholding, CPP, tax and return,
the payroll remittance's day, OpCo's business income and tax, the estate). Those figures are what the engine gave before
Ontario's holidays: the response then differed only in the instalment's and its withdrawal's date (February 15),
compared field by field.

- The Employer Health Tax: the year's remuneration $1,300,000, within the $5,000,000 limit, so the $1,000,000 exemption;
  over $400,000, the rate 1.95%: 1.95% × $300,000 = $5,850 (`payrollTax`).
- Over the $1,200,000 instalment threshold, it's paid by monthly instalments (Employer Health Tax Act s. 3(1)), due
  February 15 of the year and the 15th of each of the next 11 months (R.R.O. 1990, Reg. 319 s. 2, read through e-Laws'
  API 2026-10-30); the engine pays each on the 15th of the month after the pay that passes it: January's pay passes it,
  so all $5,850 on February 15, 2027.
- February 15, 2027 is the third Monday in February (the Mondays fall on the 1st, 8th and 15th): Family Day, so the
  instalment is paid Tuesday, February 16 (the trace's PayrollRemittance of $5,850 and its withdrawal; before, February
  15). February 15 isn't a holiday of federal law (holidays/federal.json), so Ontario's own file moves it.
- OpCo's payroll $1,300,000 + its CPP $4,646.45 (2026's maximums, $4,230.45 and $416, no inflation) = $1,304,646.45.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2027 $649,635.39 (was $649,635.34). The return's tax doesn't move, so what's settled the
next spring (refund or balance) moves by the same, with the cash and balances after it; each pay's figures are checked
by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-01: Ontario's part of each pay is its T2 ÷ P to the cent (O. Reg. 138/17 s. 2 takes T4127's determination for
Ontario's tax; with the federal part apart, its deduction for the pay period), not T4127's combined (T1 + T2) ÷ P less
its T1 ÷ P, which could fall a cent as the pay rose. Withheld: 2027 $649,635.4 (was $649,635.39); what's settled the
next year and the cash after it follow by the same cents.

Re-checked 2026-11-21: the trace's T4 slips gain code 40, `otherTaxableBenefits` (RC4120: the RRSP premiums the employer
pays the plan, and the CPP and EI it paid and could no longer recover), nil here: no figure moves.
