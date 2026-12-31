Checked by hand when added (2026-11-23), worked from the law before the engine ran.

corporation-start-year-before-start with no `beforeStart`: the plan starts July 1, 2026; OpCo, all of whose shares Alex
holds, earns $100,000 a year of active business income (undated: carried on before the plan) and spends $7,300 a year on
accounting (an undated running cost, deducted from its business income), no inflation. It paid Alex $5,000 a month on
the 15th, January to June (six pays, $30,000), none after; EI-exempt (EI Act s. 5(2)(b), `eiExempt`). OpCo's cash at the
start, $50,000, is after all of that: nothing before the start moves money in the plan.

OpCo's 2026 T2 is the whole calendar year's (s. 249(1)). With no books entered for January 1 to June 30, the return
takes the plan's own figures for those days, as the plan's pay schedule gives the salaries paid in them:

- Business income (s. 9(1)): before the start $100,000 × 181/365 = $49,589.04 (January 1 to June 30), from it $100,000 ×
  184/365 = $50,410.96; $100,000.00 in the year.
- Running costs (s. 9(1), 18(1)(a)): $7,300 / 365 = $20 a day, $3,620.00 before the start and $3,680.00 from it.
- Wages (s. 9): the six pays, $30,000, and their employer CPP, 5.95% × ($5,000 − $291.66) = $280.15 a pay (T4127 2026),
  $1,680.90; no EI, no second additional CPP.
- Active business income $100,000 − $7,300 − $30,000 − $1,680.90 = $61,019.10; taxable income (line 360) $61,019.
- Federal: 38% × $61,019 = $23,187, less the 10% abatement $6,102 and the small business deduction 19% × $61,019 =
  $11,594 (within the $500,000 business limit), each line in dollars: $5,491.
- Ontario: 11.5% × $61,019 = $7,017, less its small business deduction prorated by days across July 1, 2026's rate cut
  (Taxation Act, 2007 s. 31(4)(e), (f); `tax/corporate/2026/on.json`): 8.3% × $61,019 × 181/365 = $2,511.48 and 9.3% ×
  $61,019 × 184/365 = $2,860.70, $5,372: $1,645.
- OpCo's cash at 2026's end: $50,000 + $50,410.96 − $3,680.00 = $96,730.96 (only what's from the start moves; the tax is
  due in 2027, no instalments in a first year with no opening).

Before the change the return took the salaries before the start but the business income and running costs from the start
alone: a loss of $50,410.96 − $3,680 − $31,680.90 = $15,050.06 carried forward.

The engine agreed: active business income $61,019.10, taxable income $61,019, federal $5,491 (basic $23,187, abatement
$6,102, small business deduction $11,594), Ontario $1,645 (basic $7,017, small business deduction $5,372), payroll
$31,680.90, cash $96,730.96. The row's businessIncome and runningCosts are the run's, from the start ($50,410.96,
$3,680.00); the return takes the year's.
