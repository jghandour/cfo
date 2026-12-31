---
title: "Room and last year's return"
order: 8
---

Each person's opening position, from CRA My Account and the latest notice of assessment.

Not covered: any social security agreement other than the Canada-United States one, and a plan starting before the first
year this has the tax tables for (the error names it).

### TFSA room

The contribution room available on January 1 of this year, less what you've contributed since. Each year's new room is
added. Deposits stop at your room (the rest stays in the paying account, with a warning). If you're over (a negative
number), the plan charges CRA's {ref registered/tfsa.json:rules.overContributionTax.perMonthRate as=percent} a month on
the excess until withdrawals or the next January's room clear it. Each January 1 adds the year's limit and last year's
withdrawals.

### RRSP room

The notice of assessment's RRSP deduction limit for the year (the first line of its RRSP statement, before the unused
contributions come off it: those go in *Unused RRSP contributions*, which the plan takes off itself), less contributions
already made this year. New room ({ref registered/rrsp.json:rules.deductionLimit.earnedIncomeRate as=percent} of last
year's earned income, up to the dollar limit, less any pension adjustment) is added each year. A contribution to a
spousal RRSP uses the contributor's room, as group RRSP contributions use their member's. Contributions are deducted in
the year made, up to the deduction limit; the rest carries forward. Over-contributions within the
{ref registered/rrsp.json:rules.overContribution.buffer as=dollars} CRA allows (from the year after the one you turn
{ref registered/rrsp.json:rules.overContribution.bufferMinAge}) aren't flagged.

### Unused RRSP contributions

Contributions of earlier years you haven't deducted yet, from the notice of assessment (where Schedule 7 starts). They
take room from the deduction limit, are deducted with the year's own contributions, and count toward an
over-contribution from the start.

### Undeducted RRSP premiums

What the over-contribution tax counts of those contributions (the Income Tax Act's undeducted premiums): the unused
contributions less what you've received out of your RRSPs and RRIFs as income in the years they were made and since,
other than refunds of undeducted contributions (those already came off the unused contributions). A withdrawal takes
these down, but not the contributions you can still deduct. No notice shows it; left empty, it's the unused
contributions, as if you'd received nothing.

### Home Buyers' Plan, Lifelong Learning Plan

A balance you still owe your RRSP from a withdrawal under either plan, as its statement of account shows it at the
start: what you withdrew, what you've repaid and what was included in your income in place of a repayment, and the Home
Buyers' Plan's completion date (October 1 of the year after the withdrawals) or the Lifelong Learning Plan's first year
(that of its first withdrawal) and who the student was. Each year the plan designates the year's required repayment out
of that year's RRSP contributions, as far as they reach; what they don't cover is income (line 12900), and leaving
Canada or dying makes the balance left income (see [RRSP](../personal/rrsp.md)). The Lifelong Learning Plan's repayment
starts as if the student studied no more (years of study before the start the plan keeps from the file). You can make
new Home Buyers' Plan withdrawals on a dated `HOME` purchase (`Property.Purchase.homeBuyersPlanWithdrawals` on the
**Property** view) or new Home Buyers' Plan or Lifelong Learning Plan withdrawals via scheduled RRSP transfers
(`Transfer.rrspWithdrawal` under *Advanced* on the **Spending & Savings** view), opening or adding to a participation
period and carrying its repayments. At a death, where your spouse outlives you and lives in Canada, the plan elects with
them to carry the balance on (ITA s. 146.01(7), 146.02(7)): it isn't income on your final return, but your spouse's to
repay from then on, the Home Buyers' Plan's on your completion date's schedule unless they have one of their own; with
no such spouse, what is left is income on the final return.

### Net capital losses

The net capital losses of other years you can still apply, by the year of each loss (the allowable half, as CRA shows
it); they come off later taxable gains, the oldest first. Years from 1988 to 2000, at another rate, aren't taken. A loss
the plan makes is first carried back to the three years before, where it gives back tax (the year's details show where
it went and the refund, which comes with that year's balance); the rest carries forward.

### Non-capital losses

Non-capital losses of other years you can still apply (a former business's, or carrying charges past your income), by
the year of each loss, as your notice of assessment shows them; they come off later taxable income, after the capital
losses, the oldest first. Years from the plan's start on aren't taken. A year's carrying charges or rental loss past its
other income adds a balance of that year.

### Tax owing at start

What you'll still pay for last year when you file (negative for a refund), paid on April 30, or on the plan's start when
that's later.

### Last year's net tax owing

Lines 42000, 42200 and 42800 of last year's return less line 43700 and the credits it deems paid by the balance-due day
(lines 45300, 45200 and 47900): CRA's chart for net tax owing. When it or the year before last's was over
{ref tax/personal/payments.json:instalments.threshold as=dollars}, CRA's reminders ask for instalments: on March 15 and
June 15 a quarter of the year before last's, on September 15 and December 15 half of what last year's exceeds half of it
by; those before the start are taken as paid. The year before last's net tax owing goes in the plan file's `opening` as
`netTaxOwingYearBefore` (none if left out), and paying every quarter takes last year's instalment bases as
`instalmentBases`, one for each tax (line 42000 less line 41800, line 42200, line 41800, and the province's tax less the
credits it deems paid), a quarter of each a day, less what's been withheld by then. Each later year's come the same way
from the two years before it; nobody pays them after their death, and a final return's balance is due six months after
the death (June 30, deaths falling at the year's end).

### Tuition carried forward

Unused tuition and education amounts from your notice of assessment, federal and the province's, go in the plan file, in
the person's `opening` as `tuitionCarriedForward` and `provincialTuitionCarriedForward`; the page keeps them. Each year
claims what its tax takes.

### Pre-1986 capital loss balance

If you have net capital losses from before May 23, 1985, your records give a pre-1986 capital loss balance (those losses
not yet applied, less the capital gains deductions claimed since; T4037, chapter 5). It goes in the plan file, in the
person's `opening` as `pre1986CapitalLossBalance`, no more than the net capital losses of years before 1986; the page
keeps it. With it, up to {ref tax/personal/2026/federal.json:pre1986CapitalLossLimit as=dollars} a year of those losses
comes off other income, not only off gains, and each year's return carries what's left into the next.

### Last year's split-pension deduction

Line 21000 of last year's return, the pension you split with your spouse, goes in the plan file, in the pensioner's
`opening` as `splitPensionDeduction`; the page keeps it. Where the splits that give the least tax tie within five cents,
the first year keeps the one nearest it, as each later year keeps the one nearest the year before's; it's read only
where last year's spouse is still this year's.

### Donations and minimum tax carried forward

Donations not yet claimed (Schedule 9) and alternative minimum tax not yet recovered (T691), by the year they arose, go
in the plan file, in the person's `opening` as `donations` and `minimumTaxCarryover` (e.g. `{"2024": 1500}`); the page
keeps them. Ones past their five or seven years are left out, with a warning.

### GIS and Allowance before the start

The Guaranteed Income Supplement and the Allowance paid this year before the plan's start, as your T4A(OAS) so far shows
them (box 21, net supplements paid), go in the plan file, in the person's `opening` as `netSupplementsPaidBeforeStart`;
the page keeps it. The plan doesn't work them out (it pays the GIS from the July after its first year, on that year's
income): they're on the first year's return (line 14600, in net income, which the age amount, the OAS recovery and next
year's benefits read), moving no money. A plan starting January 1 has none.
