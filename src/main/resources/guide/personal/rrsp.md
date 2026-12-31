---
title: "RRSP"
order: 7
operations:
  - personal-registered-rrsp
  - personal-registered-rrsp-years
---

The RRSP calculator (the `personal-registered-rrsp` tool and `/api/v1/personal/registered/rrsp`) works out one person's
RRSP year: the deduction limit (last year's unused room plus
{ref registered/rrsp.json:rules.deductionLimit.earnedIncomeRate as=percent} of last year's earned income up to the
year's dollar limit, less last year's pension adjustment), the deduction on line 20800 and what carries forward
(Schedule 7), the {ref registered/rrsp.json:rules.overContribution.taxPerMonthRate as=percent} a month on contributions
more than {ref registered/rrsp.json:rules.overContribution.buffer as=dollars} over the limit (the T1-OVP), and each
withdrawal's tax withheld and how much of it is your spouse's income. Not covered: what the Home Buyers' Plan and the
Lifelong Learning Plan take as given.

### Your year

*Unused deduction room* and *Unused contributions* are your notice of assessment's, at the end of last year
(contributions paid before this year and not yet deducted). Earned income is last year's: pay before RPP contributions,
business and rental income, support received and a CPP disability pension, less business and rental losses and support
paid. The *pension adjustment* is last year's (T4 box 52); a *net past service pension adjustment* (T215) lowers this
year's limit and a *pension adjustment reversal* (T10) raises it. The unused room may be below zero (after a past
service pension adjustment); the limit never is: where the sum is below zero the limit is nil (Income Tax Act s. 257),
though Schedule 7 and the T1-OVP show it in brackets, and the room carries forward below zero. Where the room is below
zero by more than the {ref registered/rrsp.json:rules.overContribution.buffer as=dollars} (and any group plan amount),
all of your undeducted contributions are over (s. 204.2(1.1)(b), at nil, not below it). This year's earned income and
pension adjustment give next year's limit, as your notice of assessment states it: the room left at the end of this year
plus next year's new room, before any of next year's pension adjustment reversals or past service pension adjustments.
*Deduction to claim* is what you deduct of what you can; the rest carries forward. The
{ref registered/rrsp.json:rules.overContribution.buffer as=dollars} allowed over the limit is only for someone who
turned 18 before the year. *Undeducted premiums* is last year's T1-OVP figure, when it differs from the unused
contributions (withdrawals took it down). *Premiums before 1995* is for someone who turned 18 before 1995: what they
paid before February 27, 1995 and haven't deducted or taken out (s. 204.2(1.5)'s L, as it stood at the start of the
year); what they take out for those premiums this year goes under *Received for premiums before 1995*. What those
premiums are past what's allowed is allowed too, up to
{ref registered/rrsp.json:rules.overContribution.transitionalAmountMaximum as=dollars} (the transitional amount).

### Contributions and withdrawals

Each on its day in the year: contributions to your own RRSPs and to your spouse's; withdrawals from yours, ticked
*Spousal plan* when your spouse paid into it, and a contribution ticked *Group plan* when your employer paid it from
your pay into a group RRSP (or a PRPP) for your work and you couldn't have stopped it: what such contributions put over
the limit isn't taxed, up to what they bring past your room (the group plan amount; last year's, at its end, is on last
year's T1-OVP). A contribution in the first 60 days of next year, deductible for this year, goes under *Contributions in
the 60 days after the year*; one in this year's first 60 days that you gave on last year's return goes under
*Contributions given on last year's return* with what of it you deducted there (what you didn't is in your unused
contributions). Your employer's contributions to your PRPP (line 20810) aren't yours to deduct and lower what you can
deduct. Tax is withheld on each withdrawal by its size (in Ontario
{source "CRA, Tax rates on withdrawals: the federal and Ontario parts together": 10%} up to
{source "CRA, Tax rates on withdrawals: the federal and Ontario parts together": $5,000},
{source "CRA, Tax rates on withdrawals: the federal and Ontario parts together": 20%} to
{source "CRA, Tax rates on withdrawals: the federal and Ontario parts together": $15,000},
{source "CRA, Tax rates on withdrawals: the federal and Ontario parts together": 30%} over) and is a payment toward your
tax, not the tax.

### RRIF payments

What one RRIF (a LIF is one) paid you in the year, each on its day, with the fund's *Minimum amount* for the year (nil
the year it was set up; [RRIF and LIF limits](../personal/withdrawals.md) gives it). Nothing is withheld on what is
within the minimum; the part past it is withheld on by that part's size, as a withdrawal is. Tick *Spousal plan* on a
payment when the fund then holds what your spouse paid into a spousal RRSP: only the part past the minimum can be your
spouse's income. If you took the fund over as its successor annuitant at your spouse's death, *Paid to an earlier
annuitant* is what it paid them this year before then: it counts toward the minimum for what's withheld (CRA's T4RIF box
24), not toward what can be your own spouse's income.

### Spouse's premiums

What your spouse paid into your RRSPs this year and the two before, less what was already taxed to them for an earlier
withdrawal. A withdrawal from a spousal plan, and a spousal RRIF's payments past its minimum, are your spouse's income
up to those premiums, the earliest first, in date order, unless they die this year; nothing paid while you aren't
spouses or are living apart after a breakdown (*Apart*: each such time, from its first day inclusive to the day it ends
exclusive; none, spouses all year) is theirs, nor anything paid while either of you is a non-resident of Canada
(*Non-resident*: from the day you stop residing in Canada inclusive to the day you are resident again exclusive; a day
after the year if you aren't by its end).

### Home Buyers' Plan and Lifelong Learning Plan

A withdrawal under the Home Buyers' Plan (the T1036) or the Lifelong Learning Plan (the RC96) is no income when it is an
eligible amount (ITA s. 146.01, 146.02), and nothing is withheld on it while what you certified holds. A Home Buyers'
Plan withdrawal is one while the year's are at most
{ref registered/rrsp.json:rules.homeBuyersPlan.maxWithdrawals[2].amount as=dollars} (for withdrawals after April 16,
2024; {ref registered/rrsp.json:rules.homeBuyersPlan.maxWithdrawals[1].amount as=dollars} after March 19, 2019), nothing
is left of an earlier one at the year's start, you had a written agreement to buy or build the home before it, you are
resident in Canada when you take it and, buying the home after it, until you buy it, and you buy the home (*Home
acquired*: its day; before the withdrawal, not more than 30 days before it, or tax is withheld on it too) by October 1
of the next year; *Home not acquired* if you won't. *Owned a home*: you or your spouse, in a home you lived in, owned
the home you lived in from the start of the fourth year before to 31 days before the withdrawal, so you are no
first-time buyer, unless you take it for a person with a disability (*For a disabled person*). One that isn't eligible
but that you repay to your RRSP and designate as its repayment in time is no income (*Repaid as an excluded
withdrawal*); the contribution's part that repays it (*Excluded withdrawal repayment*) isn't deductible, nor a repayment
of the plan. A Lifelong Learning Plan withdrawal is one for you or your spouse (*Student*, the same for the whole
period) enrolled full time (*Enrolled*) who stays in the program (*Stays enrolled*; not asked in the year you die), at
most {ref registered/rrsp.json:rules.lifelongLearningPlan.maxPerYear as=dollars} a year and
{ref registered/rrsp.json:rules.lifelongLearningPlan.maxTotal as=dollars} in the period, and none once repayment begins
or after January of the period's fifth year. *Home Buyers' Plan* and *Lifelong Learning Plan* give each plan as your
statement of account shows it at the year's start: what was withdrawn, repaid (designated) and included in income so far
in the period, the completion date (October 1 of the year after the withdrawals; repayment starts the year after it, or
four years after for completion dates from 2023 to 2029) and the period's first year (left out, the year before the
completion date's; only a January withdrawal of the year after it joins the period), or the period's first year and the
years the student was one for three months or more (repayment starts in the period's third to fifth year, after two
years without, the sixth otherwise). Each year's instalment is the balance over the years left of
{ref registered/rrsp.json:rules.homeBuyersPlan.repaymentYears}
({ref registered/rrsp.json:rules.lifelongLearningPlan.repaymentYears}). Each contribution's *HBP repayment* and *LLP
repayment* is the part of it you designate as the year's repayment (together, Schedule 7 lines 24600 and 24620): it
isn't deductible, and what it falls short of the instalment is income (line 12900); left empty, nothing is designated.
Leaving Canada (*Departure from Canada*) or dying (*Date of death*) makes the balance left income that year, unless at
death your spouse and your legal representatives elect (*Spouse elects*) for your spouse to carry it on (their *From
your spouse's death*). A contribution withdrawn under either plan within 90 days of being paid isn't deductible
(*Withdrawn within 90 days*).

## Fields

- `RrspRequest.year`: the calendar year of the RRSP year; the current year when empty.
- `RrspRequest.province`: the province whose withholding applies to withdrawals (Income Tax Regulations s. 103(4)(b));
  the default province when empty.
- `RrspRequest.birthDate`: the person's birth date, for the buffer in s. 204.2(1.1) C.
- `RrspRequest.lastYearPensionAdjustment`: last year's pension adjustments from every employer (T4 box 52, T4A box 34),
  which take down this year's deduction limit.
- `RrspRequest.pensionAdjustment`: the year's pension adjustments from every employer (T4 box 52, T4A box 34), which
  take down next year's deduction limit.
- `RrspRequest.netPastServicePensionAdjustment`: the net past service pension adjustment (s. 146(1)): the PSPAs (T215)
  less PSPA withdrawals; it can be below zero.
- `RrspRequest.deduction`: the amount deducted for the year (s. 146(5)); empty, or more than can be deducted: all that
  can.
- `RrspRequest.EarnedIncome.employment`: employment income before the RPP contributions and union dues deducted for it
  (s. 146(1) "earned income" (a)(i)).
- `RrspRequest.EarnedIncome.business`: net income from a business (para. (a)(ii)).
- `RrspRequest.EarnedIncome.rentalAndRoyalties`: net rental income and royalties (para. (a)(iii)).
- `RrspRequest.EarnedIncome.supportAndOther`: support and other amounts under s. 56(1)(b), (c.2), (g) and (o) (para.
  (b)).
- `RrspRequest.EarnedIncome.cppDisability`: CPP or QPP disability pension received (para. (b.1)).
- `RrspRequest.EarnedIncome.businessLoss`: business losses, taken off (para. (e)(i)).
- `RrspRequest.EarnedIncome.rentalLoss`: rental losses, taken off (para. (e)(ii)).
- `RrspRequest.EarnedIncome.supportPaid`: support deducted under s. 60(b) and (c.2), taken off (para. (f)).
- `RrspRequest.Contribution.date`: the day the contribution was paid.
- `RrspRequest.Contribution.amount`: the amount paid.
- `RrspRequest.Contribution.spousal`: whether it was paid to a plan under which the spouse is the annuitant: deductible
  as the person's (s. 146(5.1)), but no repayment can be designated of it.
- `RrspRequest.ReportedContribution.date`: the day the contribution was paid, in the year's first 60 days, as last
  year's return reported it (its Schedule 7).
- `RrspRequest.ReportedContribution.amount`: the amount paid.
- `RrspRequest.ReportedContribution.deductedLastYear`: what of it was deducted for last year; nil when empty.
- `RrspRequest.ReportedContribution.designatedLastYear`: what of it was designated as last year's HBP or LLP repayment
  (s. 146.01(3), 146.02(3)): no premium, so out of the year's undeducted premiums; nil when empty.
- `RrspRequest.OrdinaryWithdrawal.date`: the day of the withdrawal (s. 146(8)), all income, withheld on as a lump sum.
- `RrspRequest.OrdinaryWithdrawal.amount`: the amount withdrawn.
- `RrspRequest.OrdinaryWithdrawal.spousal`: whether it is from a spousal or common-law partner plan (s. 146(1)).
- `RrspRequest.HomeBuyersPlanWithdrawal.spousal`: whether it is from a spousal or common-law partner plan (s. 146(1)).
- `RrspRequest.Payment.date`: the day the payment was made.
- `RrspRequest.Payment.amount`: the amount paid.
- `RrspRequest.Rrif.paidToEarlierAnnuitant`: what the fund paid in the year before the person became its annuitant, to
  an earlier annuitant who died (a successor annuitant's fund): it counts toward the minimum amount, none withheld on it
  (Reg. 103(6)(d.1)), but not toward the part attributed (s. 146.3(5.1)(c)(i)). Nil when empty.
- `RrspRequest.RrifPayment.date`: the day the RRIF payment was made.
- `RrspRequest.RrifPayment.amount`: the amount paid.
- `RrspRequest.SpousalPlans.contributorDiesInYear`: whether the spouse dies in the year, so nothing is attributed (s.
  146(8.7)(a)).
- `DatePeriod.from`: the first day of the period, included.
- `DatePeriod.to`: the day the period ends, excluded (half-open `[from, to)`); must be after `from`, and any day after
  the year if it does not end in it.
- `RrspRequest.LifelongLearningPlanWithdrawal.spousal`: whether it is from a spousal or common-law partner plan (s.
  146(1)).
