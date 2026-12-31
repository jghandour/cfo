Checked by hand when added (2026-11-07): a corporation that closes mid-year, its payroll's facts from the closing.

OpCo opens with $1,000,000 of cash, no business, pays Alex (72, so no CPP; EI-exempt) a single $600,000 salary on
2026-06-15 and closes on 2026-06-30, its last day; HoldCo, its shareholder in the same associated group, pays nothing.
Worked from the law before the engine ran, for what the closing changes; the salary's withholding is the payroll
calculator's (its model checks it) and the corporations' tax the corporate tax calculator's.

- The projection gives OpCo's year of payroll the closing as the day it ceased to carry on business
  (`remitting.ceasedBusiness`) and to have its permanent establishment in Ontario (`payrollTax.ceasedEstablishment`),
  and its days with one, January 1 to June 30: 181 (`establishmentDays`). The group's most days (s. 2.1(8.1)) are
  HoldCo's whole year, so no `highestDays`.
- Employer Health Tax (Employer Health Tax Act s. 2.1(2), (7)): OpCo's threshold $5,000,000 × 181/365 = $2,479,452.05,
  its $600,000 under it, so its own exemption $1,000,000 × 181/365 = $495,890.41. The group's agreement (the plan's)
  allocates it $600,000 (what its payroll can use of the year's $1,000,000), capped by its own (s. 2.1(4.0.1)(b)):
  $495,890.41. The rate for $600,000 is 1.95% (over $400,000, s. 2(2)), so the tax is 1.95% × ($600,000 − $495,890.41) =
  $2,030.14 (was nil, the whole year's exemption taking all of it). Under the $1,200,000 instalment threshold, so it's
  paid with the return, due within 40 days after June 30 (s. 5(2), (11); Reg. 319 s. 3(2); Legislation Act, 2006 s.
  89(5)): August 9, a Sunday, so Monday August 10, 2026 (s. 89(1)).
- The salary's withholding is remitted within 7 days of June 30 (Income Tax Regulations s. 108(2)): Tuesday July 7,
  2026, not July 15.
- The return due in the year, its balance is paid then from OpCo's cash, not kept back past December 31: OpCo's
  $1,000,000 less the $600,000 salary (its withholding remitted on July 7) and the $2,030.14 leaves $397,969.86, paid up
  to HoldCo as a non-eligible dividend (no CDA or GRIP); OpCo's $602,030.14 loss is HoldCo's from 2027 (s. 88(1.1)).

Re-checked 2026-11-07, from the Act: The agreement the engine files for a group that gives no percentages now allocates
the whole business limit (the owner, 2026-11-07, docs/model/corporate-tax.md, Conventions): to the largest business
income first, each no more than its own, and what's left to the member with the largest, so Schedule 23's percentages
total 100%. The largest member's T2 lines 410, 426 and 428, Schedule 23's columns 5 and 6 and Schedule 500's business
limit rise by what was left over; no tax moves (the deduction is on the least of the business income and the limit).
Nothing else moved.

Re-checked 2026-11-11, from the Act: HoldCo pays no remuneration in 2026, so it isn't an employer (Employer Health Tax
Act s. 1 "employer": one "who pays remuneration to an employee"), and OpCo is associated with no employer: no group's
agreement, its own exemption under s. 2.1(2), $495,890.41, as before. Nothing moved.

2026-11-15, a winding-up's dividends declared at the cent (worked from the request): OpCo's last dividend is paid to the
cent, half up. The payroll calculator gives the Employer Health Tax unrounded: 1.95% x ($600,000 - $1,000,000 x
181/365 = $495,890.410959) = $2,030.136986, so OpCo has $1,000,000 - $600,000 - $2,030.136986 = $397,969.863014 to pay
up to HoldCo; it is declared $397,969.86 (under half a cent past it), non-eligible (no CDA or GRIP), where it paid every
digit (shown $397,969.86). HoldCo receives $0.003014 less, and its shares, its cash, are worth that much less at the
death. The tax on them, the loss carry-back way (taxOnShares, sharesEstateTax), moves from $152,101.50 to $152,101.49:
the shares' tax at its marginal rate on $0.003014 is about a tenth of a cent, and the unrounded tax was within that of
the half cent (that last step read from the engine). Nothing else moved.
