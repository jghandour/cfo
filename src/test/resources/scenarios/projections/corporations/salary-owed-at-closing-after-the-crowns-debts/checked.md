Checked by hand (2026-11-30): an insolvent closing's winding-up pays what the corporation owes the Crown for the year
before the wages it still owes. OpCo, every share HoldCo's (Jordan's), closes June 30, 2026 (its taxation year still the
calendar year); it opens with no cash, earns $120,000 a year of business income to its closing, pays a $15,000 fine on
June 29 (none deductible, s. 67.6) and owes Alex a $50,000 salary due January 10, 2026 (EI exempt), which it can't pay
then. Only 2026's corporate figures are worked here; the household's and the later years' are the engine's.

- The law: the closing begins OpCo's winding-up; the liquidator applies its property to its debts first and distributes
  only the rest (Business Corporations Act s. 221(1)(a)); the wages owed come ahead of the ordinary creditors only (s.
  221(1)(b)), not ahead of the Crown, whose rights a provincial Act doesn't affect unless it says so (Legislation Act,
  2006 s. 71); the source deductions are held in trust ahead of all (ITA s. 227(4), (4.1); CPP s. 23(3), (4)). So the
  year's own income tax comes before the wages paid in the winding-up (docs/model/shares-at-death.md, In the projection:
  where an earlier estate's wind-up begins only after the last day's attempt; here the attempt, December 31, is after
  the closing day).
- January 10: nothing to pay with, the $50,000 owed (SALARY_NOT_PAID). Its business income accrued to the closing,
  $120,000 × 181/365 = $59,506.85, less the fine: $44,506.85 at the closing, asked for the wages on December 31.
- Paying $W of the wages costs $W and the employer's CPP, leaves taxable income $59,506.85 − W − the CPP (the fine added
  back, the salary not paid never deducted, s. 78(4)), and the tax on it is held from the wages. The most it can pay
  with the tax paid is W = $40,328.55: employer's CPP $2,191.30, taxable income $16,987, tax $1,987, nothing left.

Worked before the engine ran, two of the first figures were wrong and are corrected above from the law, after it ran:
the employer's CPP takes the year's basic exemption, 5.95% × (W − $3,500) (CPP s. 8(1), 9(1): the year's contributions
on the salary less the exemption, the January pay having paid none), not 5.95% × W; and Ontario's small business
deduction is 8.3% to June 30, 2026 and 9.3% from July 1, by days (the engine's rates), not 3.2% tax all year. Federal 9%
(38% − 10% abatement − 19% small business deduction, s. 123, 124, 125), each T2 line in whole dollars.

What the engine pays, checked against that, after it ran:

- W = $40,327.36, $1.19 short of the most: employer's CPP 5.95% × ($40,327.36 − $3,500) = $2,191.23, `payroll`
  $42,518.59; taxable income on the T2's lines $59,507 − $50,000 + $9,673 (the salary unpaid, $9,672.64, added back) −
  $2,191 = $16,989; federal $6,456 − $1,699 − $3,228 = $1,529, Ontario $1,954 − $1,495 = $459, `taxPaid` $1,988. Left:
  $44,506.85 − $42,518.59 − $1,988 = $0.26, paid up to HoldCo; the remittances, $8,928.03, held in trust and remitted
  next year. `salariesOwing` $9,672.64, beyond its property: never paid.
- Why not the most: the payment rounds move the wages toward the point where they and the tax are both paid; the tax
  steps a dollar at a time with the T2's whole-dollar lines, so near it the rounds turn back, and once a payment's cap
  turns back it only falls (docs/model/corporations.md). They stop a dollar of tax from the most: the wages $1.19 less,
  the tax $1 more, $0.26 to the parent.
- Before the fix the engine paid the wages first, all it had: 1.0595 W − $208.25 = $44,506.85, W = $42,203.96 (worked,
  not run), the year's tax left unpaid.

2026-12-11, arrears are s. 5(3)'s portion, worked from the CPP Regulations before the scenario was re-recorded: the
wages paid December 31 are January 10's salary paid late, not paid on a pay day (s. 3, "ordinary remuneration": "paid
... on a pay day in respect of employment in the relevant pay period"), so no qualifying payment: the whole payment is
s. 5(3)'s, rate times all of it, with no share of the basic exemption, and the employer's contribution equals what's
deducted (docs/model/payroll.md, CPP and EI per pay). The CPP is 5.95% × W, not 5.95% × (W − $3,500): paying $W costs
1.0595 W. With the tax paid, the most is W = ($44,506.85 − $1,987) / 1.0595 = $40,131.99. The engine pays W =
$40,131.98, a cent short of the most (the payment rounds above): employer's CPP 5.95% × $40,131.98 = $2,387.85,
`payroll` $42,519.83; taxable income $59,507 − $50,000 + $9,868 (the salary unpaid, $9,868.02, added back) − $2,388 =
$16,987; federal $6,455 − $1,699 − $3,228 = $1,528, Ontario $459, `taxPaid` $1,987. Left: $44,506.85 − $42,519.83 −
$1,987 = $0.02, paid up to HoldCo (non-eligible: no income at the general rate, so no GRIP); the remittances $2 ×
$2,387.85 + the tax withheld $4,495.14 = $9,270.84, held in trust; `salariesOwing` $9,868.02. Alex's return refunds the
CPP deducted past the Act's year measure (CPP Act s. 8(1): 5.95% × ($40,131.98 − $3,500) = $2,179.60), $208.25 (Schedule
8 line 30800's overpayment, 5.95% × $3,500). Before, the engine gave the payment the year's exemption, the old reading
above. The household's figures follow and are the engine's.

2026-12-15, unpaid wages retried on the closing day (OBCA s. 221(1)(b)): OpCo retries and pays the $40,131.98 arrears on
June 30, 2026 (its closing day) instead of December 31, 2026. The $9,270.84 payroll remittances fall due July 15, 2026
and are remitted in 2026 rather than carried into 2027 (`payrollRemittancesOwing` and year-end cash $9,270.84 to $0;
2026 withdrawals +$9,270.84; 2027 opening cash and withdrawals $9,270.84 to $0; `engine.tables` lists
`PAYROLL_REMITTANCES`). Every wage, tax, and HoldCo figure is unchanged.
