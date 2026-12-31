---
title: "Income"
order: 9
---

Pay comes only from your incomes: the plan assumes nothing else.

### Salary

Gross pay per pay period from a pay stub (amount and frequency, e.g. BIWEEKLY), or the yearly amount as YEARLY. It ends
the day before the retirement date unless you set an end ([a date or an event](../planning/ends-at.md)), and grows as
you say ([none](../planning/grows.md) unless you do). A salary from one of the plan's corporations pays no EI while you
control more than {source "Employment Insurance Act s. 5(2)(b)": 40%} of its voting shares, or while you're related to
it (you, your spouse, a child, a parent or another relative controls it) unless CRA has ruled your employment would be
the same at arm's length (deemed at arm's length): worked out from its shareholders and the plan's family. Tick
*EI-exempt* where your employment isn't insurable otherwise (a company outside the plan you or a relative control, or
one you don't deal with at arm's length in fact). *Pension adjustment* is T4 box 52, which lowers next year's RRSP room.
Tax is withheld by the province you report to work in: a corporation in the plan's, or for pay from outside the plan its
*Province of employment* (until chosen, where you live); the return still taxes you where you live.

### Pays: an amount or a target

A salary pays its amount, or a target that rises with wages, spread over the year's payments (a part year's fewer
payments pay it all): the YMPE (the base CPP's most) or the YAMPE (the full CPP's most), so CPP stays at its maximum, or
the most RRSP room (next year's dollar limit ÷
{ref registered/rrsp.json:rules.deductionLimit.earnedIncomeRate as=percent}); a target asks for no amount or growth.
Optimize can search it for a salary from a corporation in the plan.

### Bonus

A bonus is a *SALARY* income with *Bonus to* naming the salary it comes with: it's paid by that salary's employer (its
*Paid by*, province of employment and EI exemption, which a bonus doesn't name), on its own date, against that salary's
pay in the pay period the bonus falls in (from one of the salary's pay days to the next, the year before's last for a
January bonus). In the plan's first year that last pay isn't in the plan: it goes in the plan file on the salary, as
`lastPayLastYear`, its `payDate` and its `regularRemuneration` as the stub had them (`grossPay`, `arrears`,
`taxableBenefits`, and what was taken off it: `registeredPlanContributions`, `supportPayments`, `unionDues` and
`enhancedCpp`, the CPP's first and second additional parts); left out, a January bonus is withheld on as if no pay fell
in its period. Tax is withheld on it as a bonus, against the year's pay from that employer
({source "Income Tax Regulations s. 103(1)": 10%} federally when the year's pay from the employer, the bonus included,
won't pass {source "Income Tax Regulations s. 103(1)": $5,000}; else the bonus spread over the year's pays), and its CPP
and EI count toward that employer's maximums. A bonus pays a fixed amount; one into an RRSP goes in less its CPP, EI and
the tax withheld on what's left, what goes in off its taxable amount (T4127's F3), as a salary paid into an RRSP does:
its pay's CPP, EI and tax come out of the salary's cash first, then out of what goes into the RRSP; one into a group
RRSP is the employer's contribution, as a salary's is: taxed as pay and deducted as an RRSP contribution, CPP applying,
EI not. Without *Bonus to*, a salary is its own employer's pay.

### CPP and EI not recovered at the start

What a salary's employer failed to deduct from its pays before the plan's first year and hasn't recovered (its payroll
records, last year's `deductionsNotRecovered`) goes in the plan file on the salary, as `deductionsNotRecovered`: each
its pay's `payDate`, `cpp`, `secondAdditionalCpp` and `eiPremiums`. A pay of the plan within the 12 months after one may
recover it (CPP Act s. 21(4), EI Act s. 82(6)); one not recovered by then is a taxable benefit given with the employer's
next pay. Each must be dated before the plan's first year and within the 12 months before it; a bonus's are its
salary's. Left out, none.

### A one-time salary

A salary paid once (*SINGLE*) that isn't a bonus asks for *Days paid for*: the days of the period the payment is for
(the plan file's `daysInPayPeriod`, e.g. 181 for January 1 to June 30). Paid while its employer pays you a regular
salary (on or after one of its pays and on or before another that year), it isn't on one of your pay days: CPP is on all
of it, with no basic exemption, and the days aren't read. Paid where no regular salary from that employer is being paid
(before its first pay, after its last, or with none), its day is your pay day for the days it's paid for, and its basic
exemption is the greater of {source "CPP Regulations s. 5(5)(c)": $3,500} × the days ÷ 365 and
{source "CPP Regulations s. 5(5)(c)": $67.30}.

### Dividends

From a corporation you own. The type is on the T5 slip: box 24 eligible, box 10 non-eligible (small-business and
holding-company dividends are usually non-eligible). From a corporation in the plan, one typed past what its GRIP or CDA
holds is paid as non-eligible (its election); to let its pools decide, draw on it in Strategy's order instead (see
[Paying you](../planning/corp-pays.md)). Retiring doesn't stop it: it pays for life unless you set an end.

### Group RRSP contributions

An employer's contributions are a *SALARY* income paid into the group RRSP account (*Paid into*): taxed as pay (CPP
applies, EI doesn't) and deducted as RRSP contributions, so they don't come out of your budget. Untick the account's
*Could stop contributions* when the plan gives you no election (or other right) to stop them in the 12 months before
each one, short of their going to another RRSP or a pension plan: then what they put you over your RRSP deduction limit
is allowed untaxed, up to what they bring past your room (the group plan amount). Most plans let you change what goes
in, so it's ticked.

### U.S. social security

A U.S. social security benefit (retirement, survivor's or disability), in Canadian dollars at the rate you'd report it
(CRA's average or the day's rate for the year), before any Medicare premiums taken from it. Nothing is withheld from it
in the United States for someone living in Canada (the Canada-U.S. tax treaty, Art. XVIII(5)(a)): it's taxed here as a
CPP benefit would be, on line 11500, with {ref tax/personal/{year}/federal.json:usSocialSecurityExemptRate as=percent}
of it deducted on line 25600, and {ref tax/personal/{year}/federal.json:usSocialSecurityDeductionRate as=percent} more
where the person has received it since before 1996 (the person's *U.S. social security since before 1996*). Not pension
income for the pension amount or for splitting. It starts on the plan's first day unless you set a start, pays for life
unless you set an end, and rises each year with the plan's inflation unless you give it another growth. For the GIS it's
pension income: its end or a cut lets a statement of estimated income be filed.

### Other

Money you receive that isn't taxable, such as a gift or a bank's promotional payment: deposited in full, not taxed, from
outside the plan (it names no payer). Check first that yours isn't taxable.

## Fields

- `SalaryIncome.frequency`: how often it is paid (e.g. BIWEEKLY), or YEARLY for the yearly amount.
- `SalaryIncome.eiExempt`: its employment is not insurable whatever the plan's holdings and family say, so no EI on it:
  paid by a corporation outside the plan whose voting shares the employee controls more than
  {source "Employment Insurance Act s. 5(2)(b)": 40%} of, or that is related to them (Employment Insurance Act s.
  5(2)(i)), or by one they don't deal with at arm's length in fact though not related (Income Tax Act s. 251(1)(c)).
  Left unticked, a salary from one of the plan's corporations is still exempt on each pay made while the employee
  controls more than {source "Employment Insurance Act s. 5(2)(b)": 40%} of its voting shares (their own, those of a
  trust they are the only trustee of, and all those of a plan corporation they control; a spouse's are not theirs; where
  no shareholder lists holdings, each holds one voting share: two shareholders half each, so more than
  {source "Employment Insurance Act s. 5(2)(b)": 40%} each), or while the corporation is related to them (Income Tax Act
  s. 251(2)(b): they or a relative control it, alone or in a related group) and it isn't deemed at arm's length, worked
  out from the corporations' shareholders and the plan's family.
- `SalaryIncome.deemedAtArmsLength`: CRA (the Minister of National Revenue) has ruled that the employment, by one of the
  plan's corporations related to the employee, would have been on a substantially similar contract at arm's length,
  having regard to all its circumstances (pay, terms, duration, the work), so it is deemed at arm's length and insurable
  (Employment Insurance Act s. 5(3)(b)). A ruling the employee or the corporation asks CRA for (a CPP/EI ruling);
  unticked, none: the employment of a related person isn't insurable. It doesn't make insurable the employment of one
  who controls more than {source "Employment Insurance Act s. 5(2)(b)": 40%} of the voting shares. Only for a salary
  from one of the plan's corporations.
- `SalaryIncome.provinceOfEmployment`: where the employee reports for work; empty, the paying plan corporation's
  province, or where the employee lives for pay from outside the plan.
- `SalaryIncome.bonusToId`: the salary it is a bonus to, paid by that salary's employer with its pays; empty, a salary
  of its own.
- `SalaryIncome.payer`: the name of who pays it, as a label; not used in the projection.
- `SalaryIncome.notes`: anything worth remembering about it, kept with the plan; not used in the projection.
- `LastPayLastYear.payDate`: the day of the salary's last pay of the year before the plan's first, as its stub has it.
- `DividendIncome.dividendType`: whether it is an eligible or a non-eligible dividend.
- `DividendIncome.frequency`: how often it is paid.
- `DividendIncome.payer`: the name of who pays it, as a label; not used in the projection.
- `DividendIncome.notes`: anything worth remembering about it, kept with the plan; not used in the projection.
- `UsSocialSecurityIncome.frequency`: how often it is received (MONTHLY as the Social Security Administration pays it).
- `UsSocialSecurityIncome.payer`: the name of who pays it, as a label; not used in the projection.
- `UsSocialSecurityIncome.notes`: anything worth remembering about it, kept with the plan; not used in the projection.
- `OtherIncome.frequency`: how often it is received.
- `OtherIncome.payer`: the name of who pays it, as a label; not used in the projection.
- `OtherIncome.notes`: anything worth remembering about it, kept with the plan; not used in the projection.
