---
title: "Payroll"
order: 1
operations:
  - payroll
  - payroll-years
---

The **Payroll** page under **Calculators** works out an employer's year of payroll in Ontario as its payroll does, the
federal tax as the Income Tax Regulations prescribe it and Ontario's by CRA's payroll deductions formulas (T4127): each
pay's deductions (its pay stub), each employee's T4 and their return on it, the employer's T4 Summary, its remittances
as Form PD7A's vouchers, dated, and the province's payroll tax on its return's lines.

### The year

The year every pay is in, the inflation that grows the tables past the last published year, and the province of
employment.

### Employees

Each employee's facts for the year, the same on every pay: how often they're paid, their age (CPP from 18 to 69) or
birth date (in the year of the 18th or 70th birthday, the months CPP is deducted in come from it), under more the *CPP
months* (T4127's PM: from the month after the 18th birthday to the month of the 70th or of death, each maximum prorated
by them), *CPP stopped* for one who gave a CPT30 before the year (made after 65 is reached and in effect from the next
month, so refused before the year of the 65th birthday, in that year on an undated pay, and on a pay dated before the
first month an election made after the birthday has effect in), the *Election to stop contributing*'s month for one
given in it (from the day after the 65th birthday to the day before the 70th, as the form has it) (no CPP on a pay dated
after it, and the year's maximums prorated to the months before it, CPP Act s. 17(b), 19(b)), whether they're EI-exempt,
their TD1 claims (empty: the basic personal amounts), the province's TD1 dependants for its tax reduction, the *Northern
residents deduction* (T4127's HD, on the return line 25500, at most
{ref tax/personal/{year}/federal.json:northernResidentsIncomeRate as=percent} of net income), the deductions a tax
services office's letter authorizes for the year (F1), by kind (*Authorized: child care*, *support*, *employment
expenses*, *RRSP contribution*, each deducted on its line of the return), and what this employer paid and deducted
before the first pay listed (T4127's year to date, its CPP and EI what those pays required, deducted or not: CPP, the
second additional CPP at {ref cpp/{year}.json:employeeRates.secondAdditionalRate as=percent} between the YMPE and the
YAMPE, EI, bonuses and what was deducted from them, the insurable earnings (T4 box 24; empty, the remuneration), RPP
contributions and union dues (boxes 20 and 44, deducted on the return), the *Support deducted before* under an order
dated before May 1997 (T4127's F2, off what the federal tax's year counts as paid and deducted on the return, line
22000), and the *Last pay before*, the latest one's gross pay, arrears and benefits, which a bonus paid on its own takes
as its period's pay for Ontario's tax); its remuneration by month has no month after the first listed pay's. *A pay
period ends on*: the end of one of the employee's pay periods where it isn't a pay date (a Friday's pay for the week to
Thursday): the year's weekly or bi-weekly periods are those ending in it (CPP Regulations s. 5(6)), so a year can have
53 periods with 52 pays dated in it. *Months excluded by disability* (CPP Act s. 12(1)(b)): no CPP on a pay in them, and
the year's maximums count the other months only.

### Pays

Each pay in the year, in order: its date (on whose schedule a year has 27 bi-weekly or 53 weekly pays, T4127's P; a pay
outside the CPP months deducts no CPP; undated, pay k is taken as paid in month 12k/P + 1, a convention), gross pay, a
bonus or, under more, a retroactive increase with the previous pay and the pays it covers (Income Tax Regulations s.
103(3)), the RPP or RRSP contributions directed from the pay and from its bonus (T4127's F and F3, off the taxable
income as far as deducted, and deducted on the return), *Of them, to an RPP* (those to a registered pension plan, or
deductible ones to a retirement compensation arrangement: T4 box 20 holds them, not an RRSP's), union dues (line 21200),
support under an order dated before May 1997 (line 22000), non-cash taxable benefits (pensionable and taxed, not
insurable), of F and F3 the premiums the employer pays the plan itself as a benefit (the API's
`employerPaidRegisteredPlanContributions` and `bonusEmployerPaidRegisteredPlanContributions`: a group RRSP's, not taken
from the take-home pay), and the pays left when an authorized deduction started (T4127's PR). *Arrears* (an earlier
period's pay paid with this one) are part of the period's pay for EI and tax, on the two together (Income Tax
Regulations s. 102(1)), not as a bonus; for CPP they aren't this period's ordinary remuneration (CPP Regulations s. 3),
so take no share of the basic exemption: the rate on all of them, with a bonus paid with them (s. 5(3)). The missed
period's share goes unused, so the year's CPP deducted can exceed what the year requires, the difference refunded on the
employee's return as an overpayment. *Owed at death*: pay the employee earned before dying and was owed, paid to the
estate: income tax withheld as from the estate's pay, with no TD1; CPP as on the year of death's pay, within the CPP
months to the death (none paid in a later year, nor where CPP didn't cover the death: after an election to stop or the
70th birthday); no EI. A pay dated after the date of death must be owed at death, and the date of death is in the pay's
year or before it, never before the birth date. *Not on a pay day*: paid on a day that isn't the employee's pay day (a
one-time payment between a regular salary's pays): none of it is ordinary remuneration, so it takes no share of the
basic exemption and CPP is on all of it (CPP Regulations s. 3, 5(3)). *Days in the pay period* (`daysInPayPeriod`): for
an employee not ordinarily paid at a frequency, as a one-time payment where the employer pays no regular salary at the
time, the days of the period the payment is for; its share of the basic exemption is then the greater of
{source "CPP Regulations s. 5(5)(c)": $3,500} × the days ÷ 365 and {source "CPP Regulations s. 5(5)(c)": $67.30} (CPP
Regulations s. 5(5)(c)), not its frequency's. Not with *Not on a pay day*. *Every four weeks* (`QUADRI_WEEKLY`) is 13
pays a year. *By the hour* (`HOURLY`) and *By the day* (`DAILY`): each pay is an hour's or a day's, its share of the
basic exemption {source "CPP Regulations s. 5(5)(a)(i)": $1.75} or {source "CPP Regulations s. 5(5)(a)(ii)": $14.58};
*Pays in the year* (`payPeriodsInYear`) gives the hours or days the employee is expected to be paid for, the tax's pays
in the year (2,000 or 240 when left out). A ten months' employee, ordinarily paid only for 10 months of the year (a
school year), is paid *22 a year* (`TWENTY_TWO_A_YEAR`, {source "CPP Regulations s. 5(5)(b)(i)": 22} payments), *Twice a
month, for ten months* (`SEMI_MONTHLY_FOR_TEN_MONTHS`, 20) or *Monthly, for ten months* (`MONTHLY_FOR_TEN_MONTHS`, 10):
the year's pays for the tax and each pay's share of the basic exemption (CPP Regulations s. 5(5)(b)) are those.

### The tax

Each pay counts what the pays before it deducted: CPP and EI stop at their yearly maximums. The federal tax is the
Income Tax Regulations' (s. 102): the pay (less its RPP, union dues, support and enhanced CPP) counts as the mid-point
of its range in Schedule I, × the pays in the year; the tax on that less the personal credits, EI and CPP, ÷ the pays,
to five cents; past Schedule I's last range, or quarterly, twice a year or yearly, the year's expected tax in proportion
(s. 106). That year is the year as the employer knows it: the year to date, the pays listed before, this pay, and each
pay period listed after at this pay period's rate, its CPP counted only where its pay is in the CPP months; a pay period
with no pay listed isn't paid, and a payment *Not on a pay day*, or a pay at another frequency than this one's, pays
none. Where this pay is itself one not on a pay day, or a bonus paid with no regular pay for its period, the later pay
periods are taken at the last regular pay listed before it, else the *Last pay before*, else nil (a convention: the law
says only what may reasonably be expected). So list the year's pays, or give the year to date for those before the first
listed: a single pay alone is taken as its year's only pay. Ontario's is T4127's (Option 1). Employers' payroll software
works the federal tax by T4127 instead, so it withholds about
{source "the engine at 2026's figures, $1,000 to $3,000 bi-weekly": $300} to
{source "the engine at 2026's figures, $1,000 to $3,000 bi-weekly": $400} a year less on regular pay; the return settles
it. A bonus's federal tax is s. 103's: {ref payroll/non-periodic/federal.json:lowIncome.rate as=percent} where the
year's remuneration may reasonably be expected to be
{ref payroll/non-periodic/federal.json:lowIncome.remunerationUpTo as=dollars} or less (the pays before it, it, and the
year's later pay periods listed at this pay period's rate: a later raise or bonus isn't known yet), else the pay's tax
with the bonus spread over the year less without it, × the pays. Ontario's part of a bonus paid with no regular pay in
its period takes the employee's most recent pay as the period's (T4127: "If I = 0, use the most recent I"): the last pay
listed before it, or the *Last pay before*. A bonus paid on its own on another day of a pay period whose regular pay was
paid already (in January, perhaps December's) is withheld on against that pay, federally and for Ontario, where the
request gives it (the API's `payPeriodRegularRemuneration`: that pay's gross pay, arrears and benefits, and its RPP,
support, union dues and enhanced CPP; Income Tax Regulations s. 103(2)(a)(i)). A bonus's part that's a non-cash benefit
(the API's `bonusNonCashBenefit`, such as an employer's contribution to a group RRSP the employee can't withdraw) is
taxed and pensionable with it, but not insurable (nor in the EI the year's expected tax credits, s. 106; the earlier
bonuses' parts are the year to date's `bonusesNonCashBenefits`) and not in the take-home pay. Under each employee, the
return's tax on their T4 alone beside what was deducted: the refund or balance owing, with the CPP and EI deducted past
the year's refunded (lines 44800 and 45000).

### A pay with too little cash

Where a pay's benefits leave its cash (the pay, arrears and the bonus's cash part) short of its deductions, the cash
bears the income tax first, then CPP, then EI, each whole where it can, else none (no Act says how much of them a short
pay deducts: the API's `cppNotDeducted`, `secondAdditionalCppNotDeducted` and `eiPremiumsNotDeducted` say what the
employer didn't deduct, each at most the pay's own, a request being refused where what they leave deducted is more than
the cash bears after the tax); then the support, union dues and RRSP or RPP contributions asked for, none where CPP or
EI is short, each whole where the cash bears it, else none (no Act says how much of them an employer deducts: the API's
`supportPaymentsNotDeducted`, `unionDuesNotDeducted`, `registeredPlanContributionsNotDeducted` and
`bonusRegisteredPlanContributionsNotDeducted` say what the employer didn't deduct, a request being refused where what
they leave deducted is more than the cash bears); the tax is worked on the CPP and contributions actually deducted, and
where the federal tax is worked on the year expected (past Schedule I), the year's later pay periods take off what their
own cash would bear. The pay shows what it couldn't take (tax not withheld, the employee's to pay on the return; CPP and
EI not deducted, which the employer pays and may recover from a later pay; contributions not deducted, which aren't),
and nets nil, never less. EI not deducted isn't in box 18, but the return's EI credit (line 31200) takes it.

### Deductions not recovered

The CPP and EI the employer failed to deduct from an earlier pay and hasn't recovered, each with that pay's date: last
year's result's, or this year's before the first pay given. A later pay within the 12 months after it (to the same day a
year on) deducts, besides its own, at most one earlier CPP amount and one EI amount, each whole, the oldest that fits
first (CPP Act s. 21(4), EI Act s. 82(6)). What's still not recovered when its 12 months end is a taxable benefit the
employer gave (in box 14, 26 and code 40), added to the next pay, or on its own on that day where no pay follows in the
year. The year's result lists what's left whose 12 months run into the next year. Each date before the first pay and
within the 12 months before it, each amount at most its year's maximum. An employee with no pays in the year but amounts
lapsing in it: their pays left empty, each lapse is a pay of its own on its day with nothing deducted (there's no
payment to deduct from), the T4 boxes 14, 26 and code 40; each entry is then dated before that year and lapses in it.
Such an employee's date of death, in the year, is given on the employee (with pays, on each pay): what's outstanding
lapses then, a pay of its own on the day of death, and the CPP months end with its month. The benefit takes no share of
the basic exemption, with a pay or on its own: it's the contribution owed on the earlier pay, not this pay period's
ordinary remuneration (CPP Regulations s. 3), so CPP is on all of it (s. 5(3)), with any arrears or bonus paid with it.

### Remitting

The remitter type comes from the average monthly withholding of the years before: what the employer and its associated
corporations were required to remit and the months it was for (Income Tax Regulations s. 108(1.2)). With none given, or
no month with anything to remit, there's no average, and the employer remits monthly. Quarterly where either year
before's average is under {ref payroll/remittances.json:remitterTypes[0].averageMonthlyWithholdingBelow as=dollars} and
the employer remits quarterly and has remitted and filed on time, by the 15th of the month after each quarter; from the
second year before's, monthly under
{ref payroll/remittances.json:remitterTypes[1].averageMonthlyWithholdingBelow as=dollars}, by the 15th of the next
month; twice a month under {ref payroll/remittances.json:remitterTypes[2].averageMonthlyWithholdingBelow as=dollars}
(pays to the 15th by the 25th, later ones by the 10th of the next month); above it four times a month, by the third day,
not a Saturday or holiday, after the 7th, the 14th, the 21st and the month's last day. A remittance due on a holiday (a
Sunday, or one of the federal holidays; not Ontario's own, such as Family Day, nor a city's civic holiday, which isn't
taken) may be paid on the next day that isn't: each shows the day it's due and, where it differs, the day it's payable
(Interpretation Act s. 26), as the payroll tax's instalments do. Each remittance's gross payroll is in dollars, a
quarterly remitter's its quarter's last month's only. This year's own average, for the years after, is under the
remittances. An employer the second year before makes an accelerated remitter that elects to remit by the year before's
average (s. 108(1.11)) remits as that average makes it, where it's lower: monthly under
{ref payroll/remittances.json:remitterTypes[1].averageMonthlyWithholdingBelow as=dollars} (and so quarterly where that
year's is under {ref payroll/remittances.json:remitterTypes[0].averageMonthlyWithholdingBelow as=dollars}), twice a
month under {ref payroll/remittances.json:remitterTypes[2].averageMonthlyWithholdingBelow as=dollars}. A new employer
that remits quarterly does so from the month it first became an employer (s. 108(1.13), (1.4)) until the end of the
quarter of the first month its pays (with the employer's CPP and EI) and its associated corporations' amounts for the
month (s. 108(1.21)) have {ref payroll/remittances.json:newEmployerMonthlyWithholdingBelow as=dollars} or more to remit,
or it hasn't remitted and filed on time; then monthly. An employer that *ceased business* (its last day) remits what it
withheld by then within 7 days of it, where that's sooner (Income Tax Regulations s. 108(2)).

### Months before

A year before's amounts month by month, from the statements of account, where they aren't in its total: what the
employer, and its associated corporations together, were required to remit for each month (Income Tax Regulations s.
108(1.2)). They add to the year's total, and each month with anything to remit counts once in its months.

### Other employers

Another corporation's amounts required to be remitted for a year before, month by month, from its statements of account,
given apart from the employer's own: they count toward the average only where it's associated with the employer in its
taxation year ending in the second calendar year after that year (Income Tax Regulations s. 108(1.2)), or where the
employer acquired the property it used in its business (by a section 85 election, an amalgamation or a winding-up into
it) in a taxation year ending in that calendar year or the two before (s. 108(1.3)). Each month is counted once in the
average's months, whoever remitted in it.

### Payroll tax

The province's tax on the year's pays, bonuses and taxable benefits, Ontario's Employer Health Tax: the rate for the
year's remuneration on what's above the exemption, which an eligible employer has whole, an associated one only as its
group allocates it (never more than its own would be), and none over
{ref payroll/payroll-tax/on.json:exemptionPayrollLimit as=dollars}; monthly instalments once the year's pay passes the
instalment threshold; see [When tax is paid](../planning/payments.md). An employer with a permanent establishment in the
province only part of the year has the exemption and the threshold for those days' share of the year; a group's
threshold is its longest-established member's, by the most days any of them had an establishment in the province. An
employer in more than one group has what they allocate it together, never more than its own would be. Remuneration paid
apart from the pays (a taxable benefit given on its own day), each on the day it's paid in the year, counts with theirs;
nothing is deducted from it here. The establishment's province is whose payroll tax the employer pays, among those this
has the rules for; empty, the province of employment's. An employer whose establishment in the province *ceased* before
the year's end (its last day there) files its return and pays the balance within 40 days after (Employer Health Tax Act
s. 5(2), Reg. 319 s. 3(2)); its days with an establishment are then those to that day unless given. The year's
instalments are sized by the year's estimated remuneration in the province in its first two years subject to the tax, by
last year's remuneration there after (both from the employer's own records and last year's return); empty, the pays
here. The years before subject to the tax (calendar years it paid remuneration in the province, owing tax or not: a
taxpayer under the Employer Health Tax Act s. 1 and 2(1), its exemption covering it or not; from its past returns and
payroll records) decide its instalments: until two years in a row have passed, the year's are on its estimate of the
year's remuneration; after, on last year's (Employer Health Tax Act s. 3(4)). None given: none yet two in a row, so on
the estimate.

### Associated groups

Each group of associated employers the employer is in for the year, from the group's provincial exemption allocation
agreement: the group's remuneration in the province, the employer's own included; what the agreement allocates the
employer of the exemption; and the most days any member had a permanent establishment in the province while eligible
(empty, the whole year). Its *other members*, as the agreement lists them, each with its remuneration in the province
for the year, what it's allocated, its days with an establishment there while eligible (empty, the whole year) and
whether it's an employer the exemption is for: given, the result says the group's total available exemption amount (the
highest any member would have on its own, each within its own threshold; none over the group's threshold, Employer
Health Tax Act s. 2.1(4.0.2), (4.0.3)), and an agreement allocating more than it is refused. Not given, the allocation
isn't checked and the total isn't known. The group's remuneration is at least the employer's and its eligible members'
together, and its most days at least the employer's and any eligible member's: an employer not eligible at any time in
the year isn't in the group (s. 2.1(0.1)), so adds to neither, and is allocated nothing.

A pay of 2025 is withheld at the year's lowest federal rate, {source "S.C. 2026, c. 2, s. 2(1), (3)": 14.5%}, as its
return is (S.C. 2026, c. 2 s. 2 replaced it for 2025), where CRA's payroll formulas (T4127) had
{source "T4127 January 2025": 15%} for the pays of January to June and {source "T4127 July 2025": 14%} from July 1.

Not covered: what the payroll law asks of an employer or employee that a household's corporations never meet, a year
before the first this has the tables for (the error names it), and another province's withholding and payroll tax.

## Fields

- `PayPeriodRequest.year`: the calendar year of the pays; the year of the pay date, or the current year, when empty.
- `PayPeriodRequest.payDate`: this pay's date. The year's pays are dated on its schedule from the first of its dates in
  the year, so a pay outside the pensionable months deducts no CPP, and a year with 27 bi-weekly or 53 weekly pays has
  that many (T4127's P). Two pays of the same pay day (each its payDay where given, else its date), both on a pay day,
  are one pay period's, its basic exemption shared: the later deducts CPP on the period's pay so far less what the
  earlier did, and its frequency and days in the pay period are the earlier's. Empty: one pay each 12/P months from
  January, never joined to another pay.
- `PayPeriodRequest.payDay`: the pay day of the pay period this pay is a payment of, where it is paid on another day
  before it (CPP Regulations s. 3): a second regular salary of the same frequency, paid on the 15th in the period whose
  pay day is the 30th. The first payment of the period takes its share of the basic exemption, the next what is left,
  and the federal tax's expected year (Income Tax Regulations s. 106(1)) holds the period's earlier payments. Given only
  with a pay date, on a pay day (not *Not on a pay day*), at a frequency with pay days, in the pay's year, on or after
  the pay date and before the pay date's next date at its frequency. Empty: the pay date's own period.
- `PayPeriodRequest.birthDate`: the employee's birth date, instead of age: the age reached in the year is worked out
  from it, and in the year of the 18th or 70th birthday the pensionable months.
- `PayPeriodRequest.age`: the age reached in the year; worked out from the birth date when empty.
- `PayPeriodRequest.dateOfDeath`: the employee's death, in the year or before: their contributory period ends with its
  month (CPP Act ss. 17(a), 19(a)), so the year's pensionable months are worked out to it. Empty: none by the year's
  end.
- `PayPeriodRequest.cppElectedToStop`: the month of the pay's year (`yyyy-MM`) the employee elected to stop contributing
  (form CPT30, CPP Act s. 12(1)(c)(ii), from the day after the 65th birthday to the day before the 70th), in effect from
  the next: no CPP on a pay dated after it, and the year's maximums and basic exemption prorated to the months before
  it. Empty: none in the year.
- `PayPeriodRequest.cppElectionRevoked`: the month of the pay's year (`yyyy-MM`) an election to stop, made in an earlier
  year, is revoked in (form CPT30 Part D, CPP Act s. 12(1.1)(c)), the same on every pay of the year: a pay dated in or
  before it deducts no CPP, one after it does, and the year's maximums and basic exemption are prorated by the months
  after it to the 70th birthday's or the death's (s. 17(c), 17.1(c), 19(c)). A year to date given with it is taken as
  given: what was paid after the revocation's month. Leave `cppStopped` false with it, and give `pensionableMonths` as
  the ages or the death give them, not T4127's PM. Refused in the year an election is made (`cppElectedToStop`), before
  a year after the first an election can be made in, after the month of the day before the 70th birthday, or after the
  death's month. Empty: none revoked in the year.
- `PayPeriodRequest.arrears`: pay for an earlier pay period, missed then and paid with this one, apart from its gross
  pay: remuneration of the period it is paid in (Income Tax Regulations s. 102(1)), pensionable and insurable, in
  T4127's I; for CPP not ordinary remuneration (CPP Regulations s. 3), so with no share of the basic exemption (s.
  5(3)).
- `PayPeriodRequest.taxableBenefits`: taxable benefits given with the pay that are not paid in cash or insurable, such
  as an employer's contributions to a group RRSP the employee cannot withdraw: pensionable (T4127's PI) and taxed (in
  its I), not insurable, and not in the take-home pay.
- `PayPeriodRequest.employerPaidRegisteredPlanContributions`: of the registered plan contributions (F), the RRSP
  premiums the employer pays the plan itself as a non-cash benefit (a group RRSP, T4130), in the pay's taxable benefits:
  F as Income Tax Regulations s. 100(3)(c) lets it be, but not deducted from the cash paid.
- `PayPeriodRequest.bonusType`: the kind of non-periodic payment made with this pay (a bonus, or a retroactive
  increase); CPP and EI on it without a share of the basic exemption, its federal tax by Income Tax Regulations s. 103,
  the province's by T4127's method.
- `PayPeriodRequest.bonusNonCashBenefit`: of the bonus, the part that is a non-cash benefit, such as an employer's
  contribution to a group RRSP the employee cannot withdraw (T4130): pensionable with it, not insurable (EI Insurable
  Earnings and Collection of Premiums Regulations s. 2(3)(a)) and not paid in cash.
- `PayPeriodRequest.eiExempt`: whether the pay's employment is not insurable (Employment Insurance Act s. 5(2): the
  employee controls more than {source "Employment Insurance Act s. 5(2)(b)": 40%} of the employer's voting shares, or is
  not at arm's length with it), so no EI and no insurable earnings on it. Each pay's own, as the exclusion holds while
  its condition does.
- `PayPeriodRequest.notOnPayDay`: whether none of the pay is ordinary remuneration (CPP Regulations s. 3): paid on a day
  that is not the employee's pay day, or not for that pay period's employment, so it takes no share of the basic
  exemption.
- `PayPeriodRequest.owedAtDeath`: whether this is pay the employee earned before their death and was owed at it, paid to
  their estate (T4001): income tax is withheld as from the estate's, CPP is deducted within the months to the death, and
  it is not insurable. Given as gross pay where it is the pay period's own pay on its pay day, as arrears where it is an
  earlier period's (CPP on all of it, with no share of the basic exemption, the missed period's share left unused: the
  year's CPP deducted can then exceed what the year requires, refunded on the deceased's return).
- `PayPeriodRequest.provincialReductionDependants`: dependants under 19 and dependants with an impairment the employee
  claims on the province's TD1 for its tax reduction (T4127's Y, at its amount each).
- `PayPeriodRequest.inflationRate`: the yearly growth of the YMPE, the EI maximum, the brackets and credits for years
  after the latest reference data; 0 when empty.
- `PayPeriodRequest.RegularRemuneration.arrears`: the arrears paid with that earlier pay period's regular remuneration,
  as that pay had them.
- `PayPeriodRequest.RegularRemuneration.taxableBenefits`: the taxable benefits of that earlier pay period's regular
  remuneration, as that pay had them.
- `PayPeriodRequest.YearToDate.remuneration`: the remuneration this employer has paid this year before this pay (T4127's
  IYTD), for Income Tax Regulations s. 103(1)'s total remuneration that may reasonably be expected. Empty: the
  pensionable earnings.
- `PayPeriodRequest.YearToDate.remunerationByMonth`: the remuneration the year to date was paid in each month (1 for
  January), for the province's payroll tax instalments. Empty: all of it in the month of the first pay given.
- `PayPeriodRequest.YearToDate.bonusesNonCashBenefits`: of the year's earlier bonuses, the parts that were non-cash
  benefits, not insurable (EI Insurable Earnings and Collection of Premiums Regulations s. 2(3)(a)), so not in the EI
  premiums.
- `PayrollRequest.Employee.dateOfDeath`: the employee's death in the year where no pays are given (a pay's own date of
  death otherwise): no later payment is made to the employee (CPP Act s. 21(4), EI Act s. 82(6)), so what is outstanding
  lapses then. Empty: none by the year's end.
- `PayrollRequest.Employee.payPeriodEnd`: the end of one of the employee's pay periods on the employer's schedule where
  it is not a pay date: CPP Regulations s. 5(6) counts the periods ending in the year (T4127's P). Empty: the pays'
  dates end their periods.
- `PayrollRequest.OtherRemuneration.paid`: the day the remuneration is paid, in the pays' year.
- `PayrollRequest.OtherRemuneration.amount`: the amount paid, apart from a pay.
- `PayrollRequest.PayrollTaxFacts.province`: the province of the employer's permanent establishment, whose payroll tax
  it pays. Empty: the first pay's province of employment, or the default province.
- `PayrollRequest.PayrollTaxFacts.establishmentDays`: the days of the year the employer had a permanent establishment in
  the province and was eligible. Empty: every day to the one it ceased to have one, else all of them.
- `PayrollRequest.PayrollTaxFacts.ceasedEstablishment`: the day the employer ceased to have a permanent establishment in
  the province; empty: it did not.
- `PayrollRequest.AssociatedGroup.highestDays`: the most days any member had a permanent establishment in the province
  and was eligible, which sets the group's threshold. Empty: the whole year.
- `PayrollRequest.Member.establishmentDays`: the days of the year it had a permanent establishment in the province and
  was eligible. Empty: the whole year.
- `PayrollRequest.Remitting.newEmployerFrom`: the month of the year from which the employer is a new employer (s.
  108(1.4)(a)): the month it first became an employer, or January if it became one in an earlier year and still is.
- `PayrollRequest.Remitting.associatedMonthlyWithholding`: what the corporations associated with the employer were
  required to remit for each month of this year, together (s. 108(1.21)), which a new employer's monthly withholding
  amount counts.
- `PayrollRequest.Remitting.ceasedBusiness`: the day the employer ceased to carry on business, its last, in the pays'
  year: what it deducted or withheld on or before it and has not remitted is due within 7 days (s. 108(2)). Empty: it
  carries on.
- `PayrollRequest.PastYear.months`: the months the statement's total counts, 0 to 12.
- `PayrollRequest.OtherEmployer.woundUp`: a winding-up on which the employer acquired all or substantially all of the
  property this employer used in a business (Income Tax Regulations s. 108(1.3)(c)): its share facts immediately before,
  from which ITA s. 88(1) decides whether they are deemed associated. Empty: none.
- `PayrollRequest.WoundUp.year`: the calendar year in which the employer's taxation year ends in which it acquired the
  other employer's business property on the winding-up (s. 108(1.3)(c)).
- `PayrollRequest.WoundUp.employerId`: the employer's id among the shareholders, so s. 88(1) tests whether it is the
  parent.
- `PayrollRequest.WoundUp.shareClasses`: each class of the wound-up employer's shares immediately before the winding-up,
  with its issued shares (s. 88(1)).
- `PayrollRequest.WoundUp.shareholders`: who held shares of the wound-up employer's classes immediately before the
  winding-up (s. 88(1)); shares no listed holder holds are taken as held at arm's length.
- `PayrollRequest.WoundUp.notAtArmsLengthPersons`: persons the employer did not deal with at arm's length immediately
  before the winding-up (s. 251(1)), for s. 88(1)'s arm's-length test on the other shares.
