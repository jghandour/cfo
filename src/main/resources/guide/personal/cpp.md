---
title: "CPP (Canada Pension Plan)"
order: 2
operations:
  - personal-benefit-cpp-estimate
  - personal-benefit-cpp-statement
  - personal-benefit-cpp-estimate-years
---

Two ways to enter it, per person (*CPP from*):

Not covered: the CPP before 1975.

1. **Statement of Contributions (recommended).** In MSCA, open *Canada Pension Plan* → *View my contributions*, copy the
   table of years and pensionable earnings, and paste it into the person's *Statement of Contributions* box (the note
   under it says how many years were read). Each year's earnings are its base portion plus, from 2024, its second
   additional portion (what's above the YMPE); the letters beside a year (B, M, CS and the rest) are skipped. Future
   years come from your salary in the plan, so retiring earlier lowers CPP on its own: the plan gives the CPP each
   month's pay as it pays it, and the CPP leaves out what it doesn't count (before 18, after 70, after the form to stop
   contributing, after a death, and the months a disability pension is paid). On the **CPP** page under **Calculators**,
   enter any future earnings in *Future earnings* under *Advanced statutory inputs*.
2. **Service Canada estimate.** MSCA's estimated monthly pension at 65, × 12, as *CPP at 65 / yr*. It assumes you keep
   contributing until the pension starts, so it's too high if you stop working early. The plan grows it with wages until
   the pension starts, then with inflation.

### When it starts

Set on Strategy: the month after an age, a date, a retirement, or the January after one, from 60 to 70 (a retirement
outside them is held to them):
{ref cpp/retirement-pension.json:startAdjustments.2016.reductionPerMonthRate as=minus-percent} a month before 65,
{ref cpp/retirement-pension.json:startAdjustments.2016.increasePerMonthRate as=plus-percent} a month after
({ref cpp/retirement-pension.json:startAdjustments.2016.increasePerMonthRate scale=6000 as=plus-percent} at 70), for a
pension starting since 2016 (less for one that started earlier). Empty: at 65.

### Family allowance months and disabilities

The months you were the one receiving the Canada child benefit (or, before it, the family allowance) for a child under
{ref cpp/retirement-pension.json:familyAllowanceChildAge} are dropped from the average where that raises the pension,
left out altogether in a year you earned under the basic exemption, and give the enhanced CPP each such year at least
your earnings in the five years before you started. The plan counts its own children, from the month after each one's
birth to the month of their seventh birthday (for a child who dies, to the sixth month after its death's, which the
child benefit still counts), for the parent a child's *Family allowance* names while both are alive (the other, if they
stayed home as its primary caregiver, counts in place of the one paid the benefit), else the one the child benefit
counts it for: the first parent listed who is alive, in the months they live in Canada; enter the months for a child not
in the plan, one period a child, with its birth month (*Family allowance months*, *born*: a late disability application
in the year it turns seven asks it). For a CPP or QPP disability, enter from the month you were deemed disabled to the
month you stopped being disabled (empty: still). Where you qualify (contributions in
{ref cpp/retirement-pension.json:disability.ofLastYears} of the last
{ref cpp/retirement-pension.json:disability.lastYears} years, or {ref cpp/retirement-pension.json:disability.longYears}
years with {ref cpp/retirement-pension.json:disability.ofLastYearsLong} of the last
{ref cpp/retirement-pension.json:disability.lastYears}), it pays a disability pension from the fourth month after the
one deemed, until you recover, start your retirement pension or reach 65, when the retirement pension starts in its
place: a flat {source "ESDC, the 2026 basic monthly amount of the CPP disability benefit": $610.46} a month (2026) and
{ref cpp/retirement-pension.json:disability.retirementPensionRate as=percent} of your retirement pension worked out to
the month deemed (at most {source "ESDC, the 2026 maximum CPP disability benefit": $1,741.20}). Disabled while already
receiving your retirement pension before 65, it pays the post-retirement disability benefit instead, the flat amount
alone, to 65. The 25 years count only for an application from March 2008 (*applied*; empty: the month deemed). A
disability deemed before 1998 is taken as approved. The months the disability pension is paid are left out of the
average, and the enhanced CPP credits them with
{ref cpp/retirement-pension.json:calculation.disabilityDropInRate as=percent} of your average in the six years before
(*CPP disabilities*), from the month you actually became disabled where you applied late and were deemed disabled later
(*became disabled*; empty: the month deemed, CPP Act s. 51.3). Both are under the person's advanced fields, and on the
CPP calculator. Widowed while receiving it, your disability pension and the survivor's pension are combined and the
disability pension reduced; on a written request (*Disability pension in full*, CPP Act s. 58(7)) Service Canada can pay
the disability pension in full and reduce the survivor's pension instead, if the usual combination leaves you
financially worse off, paying it in full wouldn't, and the Minister finds it to your advantage (Regulations s. 54.4;
each its own tick, the first and last ticked to start). The month's total is the same; only the disability pension
counts as earned income for RRSP room.

### Working while receiving CPP

Until 70, CPP still comes off your pay, and each year of it adds a post-retirement benefit from the next January, for
life (in 2026 at most {source "ESDC, the 2026 maximum post-retirement benefit at 65": $54.69} a month at 65). From 65
you can stop contributing instead (form CPT30, to your employer): tick *Stops CPP contributions at 65*. That year, CPP
and its benefit count the year's maximums for the months before the one you give the form in only (the plan takes the
month you're first both past your 65th birthday and receiving the pension; the form takes one from the day after the
65th birthday to the day before the 70th), so that month's pay adds nothing once they're used. On the CPP calculator
it's *Election to stop contributing*, the month you give the form in: it counts only for the start ages already paid by
then, since the form needs the pension in pay. Post-retirement benefits already paid when the plan starts, from work
before it, go in *Post-retirement benefits in pay*: the monthly amounts Service Canada pays, added up, × 12. They're
paid for life and indexed each January as the pension is, not shared and not part of a survivor's pension.

### CPP sharing

An election for a couple (Strategy), which can lower tax when one pension is much larger: once you're both receiving CPP
(or one of you is and the other, with no CPP in the plan, is 60 or older and never contributed), the plan takes it as
approved and it starts the month after. Each of you then gives the other half of each part of your pension (before the
adjustment for your start age) times the months you lived together in the years you could both contribute, over those
years' months (CPP Act s. 65.1). It ends with the month either of you dies, a divorce, or the twelfth month after you
separate.

### Credit splits

When a marriage or common-law partnership ends, the CPP credits the two of you earned while living together are divided
between you (CPP Act s. 55 to 55.2). Through the API (`/api/v1/personal/benefit/cpp/estimate`) and the
`personal-benefit-cpp-estimate` tool, enter each division (`divisions`): the years divided (from the year you married or
living apart), the month the division took place (the month Service Canada received the application or the court's
information; it can't be before the last year divided, and may be left empty only where that year is before both the
year you reach 65 and your pension's first year), the other person's birth date, the month their own retirement pension
became payable if it did, their Statement of Contributions (pasted as yours is) and their CPP disabilities. For each
year divided, the calculator takes your share of your earnings and theirs together in place of your own, leaving out the
months either of you couldn't contribute (before 18, receiving a retirement pension, or disabled). The plan doesn't
enter divisions.

### At a death

The survivor gets a survivor's pension ({ref cpp/retirement-pension.json:survivor.age65AndOlderRate as=percent} of the
other's CPP at 65 if 65 or older), limited with their own CPP to the combined maximum, and the
{ref cpp/retirement-pension.json:deathBenefit.amount as=dollars} death benefit with its first payment, taxed as their
income. Both need the other to have contributed in at least a third of the years from 18 (and at least three), or in
ten: from a statement of contributions that's tested on its earnings and the plan's salary; from Service Canada's
estimate it's taken as met.

### The CPP calculator

The **CPP** page under **Calculators** shows the pension at each start age from 60 to 70, and for each the age from
which starting then has paid more in total than starting at 60 and at 65 (the break-even), before tax. Real counts in
dollars of the first year; nominal in each year's, which brings break-even a little earlier. If you expect to live past
it, waiting pays more over your lifetime. Each age's pension is its base portion, its first additional (the enhancement
from 2019 contributions) and its second additional (on earnings between the YMPE and the YAMPE, from 2024), monthly
before the start-age adjustment; a row opens its contributory period, year by year, with the YMPE prorated for a part
year and the years dropped out. It takes either way of entering CPP (*CPP from*); from Service Canada's estimate the
pension is all base, grown with inflation to its first year, and there's no contributory period to show. The page asks
the start ages only: what one start pays month by month, with the contributor's death, the survivor's pension and the
death benefit, is the API's (the projection asks it for each plan), so there's no page for the survivor's details.

[canada.ca: Statement of contributions](https://www.canada.ca/en/services/benefits/publicpensions/cpp/statement-contributions.html).
Statements for people who worked only in Quebec come from Retraite Québec.

## Fields

- `CppInputs.CppStatementRequest.text`: the Statement of Contributions as pasted from My Service Canada Account, read
  for the year and pensionable earnings of each row.
- `CppEstimateRequest.birthDate`: the date of birth, from which the start ages and the contributory period are counted.
- `CppEstimateRequest.inflationRate`: the yearly growth of prices and wages where none are given, as a rate; it carries
  the YMPE, indexed future earnings and the pension in pay forward, and deflates the real amounts.
- `CppEstimateRequest.asOfYear`: the year whose dollars the real amounts are in; the current year when empty.
- `CppServiceCanadaEstimate.annualAt65`: the monthly pension at the standard age that My Service Canada Account
  estimates, times twelve, as a year's amount.
- `FutureEarnings.untilDate`: the last day of work, whose month the final year's earnings are prorated to; required in
  an estimate, left out in a suggestion where none is known.
- `FutureEarnings.indexed`: whether the yearly amount grows with wages from the as-of year; not indexed when empty.
- `CppCalculator.EachAge.detailStartAge`: the start age whose year-by-year contributory period is returned; the standard
  age when empty.
- `CppCalculator.OneStart.firstPayment`: the month the retirement pension is first paid, from which the start-age
  adjustment is worked out.
- `CppCalculator.OneStart.scheduleUntil`: the last month of the schedule of amounts in pay.
- `CppCalculator.Death.date`: the contributor's date of death (ISP-1300's): its month dates the benefits, its day a
  marriage within the year before it.
- `CppCalculator.Survivor.birthDate`: the survivor's date of birth, for the ages at which their pension's rate changes
  and the years of the maximum pensionable earnings average it uses.
- `CppCalculator.Survivor.dividedWhileSeparatedIn`: the month of the effective date of the approval of a division of
  unadjusted pensionable earnings while separated (s. 55.1(1)(b)) on or after January 1, 2025, where the couple had not
  cohabited in a new conjugal relationship for a continuous year at death: the survivor's pension ceases with the
  payment for that month (s. 73(3)), or is barred altogether if at or before the month of death (s. 44.2). Empty: none
  (or use `dividedWhileSeparated` when only the pre-death bar is known).
- `CppCalculator.RetirementPension.firstPayment`: the month the survivor's own retirement pension is first paid, from
  which it is combined with the survivor's pension.
- `CppCalculator.RetirementPension.indexedFrom`: the year whose dollars its three parts are in.
- `CppCalculator.RetirementPension.adjustmentFactor`: the factor the survivor's own pension's start age gives its basic
  amount; when empty, the one for a pension first paid in `firstPayment` at their age.
- `CppCalculator.RetirementPension.reworked`: the survivor's own pension as each division of their own earnings after
  its start changed it, in order: the month the changed pension is first paid (`from`, the month after the division),
  its three parts with the division, in `indexedFrom`'s dollars, and the adjustment factor it then takes
  (`adjustmentFactor`). Their own estimate's response gives them (`reworked`).
- `CppCalculator.Survivor.postRetirementDisabilityBenefits`: the survivor's own post-retirement disability benefits
  (paid to someone already receiving a retirement pension who becomes disabled before 65), each by its first and last
  month paid; while one is paid, it stands in for the survivor's pension's flat rate where it's more.
- `CppCalculator.OwnPostRetirementDisabilityBenefit.firstPayment`: the first month the benefit is paid.
- `CppCalculator.OwnPostRetirementDisabilityBenefit.lastPayment`: the last month the benefit is paid: the month they
  stop being disabled, the month after their 65th birthday, or the month of their death.
- `CppCalculator.ContributingSpouse.birthDate`: the date of birth of the spouse or common-law partner who has
  contributed, from which the age an assignment may begin at is worked out.
- `CppCalculator.ContributingSpouse.firstPayment`: the month their own retirement pension is first paid, from which both
  pensions are assigned.
- `CppCalculator.NonContributingSpouse.birthDate`: the date of birth of the spouse or common-law partner who has never
  contributed, from which the age an assignment may begin at is worked out.
- `CppEarningsRecord.selfEmployedEarnings`: net self-employment earnings for a year (T1 line 27, CPP Act s. 14), for
  years not in `earnings`; a net loss counts as nil.
- `CppEarningsRecord.Disability.applied`: the month the application for a disability pension was made; the month deemed
  when empty.
- `CppEarningsRecord.EarningsDivision.tookPlace`: the month the division took place: the month Service Canada received
  the application for it, or the court's information for a division ordered by a judgment (CPP Regulations s. 54.2), as
  on its decision letter; the credits count from the month after. When empty, taken as before you reached 65 and before
  your pension's first payment, which needs the last year divided to be before both.
- `CppEarningsRecord.EarningsDivision.spouseBirthDate`: the other person's date of birth, for the months between their
  eighteenth and seventieth birthdays, the only ones divided.
- `CppEarningsRecord.FamilyAllowanceMonths.childBorn`: the child's birth month; the run's months from the month the
  child reaches seven are left out, and the run is read as given when empty.
