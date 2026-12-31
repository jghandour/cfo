Checked by hand when added (2026-10-30), against the Employer Health Tax's day and Ontario's Legislation Act, 2006 (read
through e-Laws' API 2026-10-30): the annual return, and the tax with it, by "March 15 of the following year" (R.R.O.
1990, Reg. 319 s. 3(1)(b)) for an employer under the instalment threshold; Sunday a holiday (s. 88(2) 1), and a time
limit on one extended to the next day that isn't (s. 89(1)).

Moved to a 2026 start (2026-11-06) and reworked from the Acts before the engine ran. The plan can't start before 2026,
and March 15, 2026 (the 2025 return's day, a Sunday) is before any pay it could hold; the next March 15 on a Sunday is
2037, the 2036 return's, so OpCo pays Alex a single $1,100,000 salary on June 20, 2036 (EI exempt), the only pay of the
year; the plan starts January 1, 2026 and runs to Alex's death on December 31, 2037 (born 1975, life expectancy 62); no
returns, no inflation.

Checked by hand: the Employer Health Tax and its day.
- The year's remuneration $1,100,000 is within the exemption's limit, so the exemption applies; the exemption is indexed
  for 2029 to 2033 and for 2034 to 2038 (Employer Health Tax Act s. 2.1.1): for 2029 to 2033, Y/Z - 1 with Z Ontario's
  CPI for the 12 months to September 30, 2023 (157.400, Statistics Canada, reference/payroll/payroll-tax/on.json) and Y
  that to September 30, 2028, the year to September 2026 (168.200) grown two years at the plan's nil inflation, 168.200:
  168.200 / 157.400 - 1 = 0.0686, 0.069 to the thousandth (s. 2.1.1(2)); $1,000,000 x 1.069 = $1,069,000, to the nearest
  $10,000 $1,070,000 (s. 2.1.1(3)); for 2034 to 2038 the ratio is 168.200 / 168.200 - 1 = 0 on the last period's
  unrounded amount, so $1,069,000 again, $1,070,000 for 2036.
- Over $400,000, 1.95% of the $30,000 above the exemption: $585 (`payrollTax`, and `payrollTaxOwing` at 2036's end).
- Under the $1,200,000 instalment threshold, so no instalments: all of it by March 15, 2037, a Sunday, so Monday, March
  16 (`payrollTaxOwingDue` 2037-03-16, the 2037 trace's PayrollRemittance of $585 and its withdrawal).

Regression only, not worked by hand: everything else (OpCo's payroll and CPP with 2036's tables as the engine estimates
them, Alex's withholding, CPP, tax and return, the payroll remittance's day, OpCo's business income, tax and its
instalments, the estate). The figures the earlier checks of this scenario (2026-11-01 to 2026-11-05) moved were 2025's;
they are not carried: the engine's cents for a $1,100,000 pay are checked by PayrollModelComparisonTest against the
model of ss. 102, 103 and 106 and Ontario's part by O. Reg. 138/17 s. 2, and a corporation's instalment and balance-due
days on a holiday run to the next day that isn't one (Interpretation Act s. 26, through `TimeLimits`).

2026-11-07, the rest of the T2 worked exactly (Schedule 500, Schedules 3, 53 and 89, the RDTOH and the dividend refund:
docs/model/corporate-tax.md, Rounding), the net tax still to the cent: 102 figures move, by at most $0.03
(afterTaxEstate, amount, balance, cash, closing, combined, corporateTax, corporations, ...). Those figures are the
corporate tax model's (CorporateTaxGroupsComparisonTest, to the cent); re-recorded, this check to be worked again in the
projection's step (docs/testing.md).

Re-checked 2026-11-21: the trace's T4 slips gain code 40, `otherTaxableBenefits` (RC4120: the RRSP premiums the employer
pays the plan, and the CPP and EI it paid and could no longer recover), nil here: no figure moves.

2026-11-23, F65 (the corporate tax design, in the history): Schedule 500's 2G is worked from the T2's lines as written,
2C line 410, 2E 2C × line 415 ÷ 90,000 in dollars, 2F line 515 (Taxation Act, 2007 s. 31(5.5.1), (5.6)), where the
engine ground the province's limit on the unrounded taxable capital. years[10]: line 415 $4,019, 2E $22,327.78, $22,328,
2G $477,672 (was $477,671). Nothing else moves. Re-recorded, each moved figure that.
