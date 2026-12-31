---
title: "Strategy"
order: 24
operations:
  - projections-top-ups
---

The plan's decisions, in three sections: when each person retires and their pensions start, where money comes from, and
taxable income targets. The wand beside an input opens Optimize with that decision ticked.

### Start from a strategy

Fills the order of sources, how registered draws are shared and the income targets from a named strategy (each made for
your plan: hover one for what it sets), replacing yours; change anything after. *Your settings* says which you're on, or
*Custom*.

- *Balanced*: non-registered first, then RRSPs, RRIFs and LIFs, corporations, TFSAs last; incomes equalized; no targets.
- *RRSP meltdown*: RRSPs first, each income topped up to the top of the federal first bracket from retirement until OAS
  starts; *to 71* keeps it through the year each turns 71.
- *Fill the bracket*: balanced, with that floor for life; *into TFSAs* sends what's topped up beyond the year's spending
  to the owner's TFSA.
- *Under the OAS recovery threshold*: balanced, with a ceiling at the threshold once OAS starts.
- *Under the GIS threshold*: non-registered, corporations, TFSAs, then registered, with a household GIS ceiling at the
  year's GIS cut-off once OAS starts.
- *Corporations first* or *last*.
- *Proportional*: balanced, a couple's registered draws shared by their balances.
- *Empty RRSPs before death*: RRSPs first, a floor at the top of the federal second bracket for life, so little is left
  to tax at death.

### Retirement and pensions

Each person's retirement date and when CPP and OAS start, and for a couple *CPP sharing* and *Pension income splitting*
(RRIF and other pension income, 65+; up to half, prorated by the months married in the year a union begins): *Lowest tax
each year* picks the split, kept nearest the year before's where that leaves the couple's tax within five cents of the
lowest, so a cent doesn't turn it around (from the plan's second year: the first isn't kept near your last return's
split), *A fixed share* moves the same share of the most one spouse may split every year (what you elect on form T1032),
or *None*.

### Where money comes from

The cash-flow account always pays first (pinned at the top; with none marked, once the plan is calculated). The numbered
list covers a shortfall after retirement, top to bottom: every account, corporation and on-demand shareholder loan.
Those under *Not drawn for shortfalls* never are: drag a row between the two lists by its grip ⠿ (or tab to it and use
the arrow keys: down from the last drawn, up from one not drawn), or *✕* to stop drawing one; a RRIF or LIF there still
pays its yearly minimum, the rest growing tax-deferred. Click a row for its details: an RRSP's or LIRA's conversion, a
corporation's dividends (see [Paying you](../planning/corp-pays.md)).

### Registered accounts between spouses

A couple's RRSPs, RRIFs and LIFs are drawn together, where the first of them is listed. *Equalize incomes* takes each
dollar from whichever of you has the lower income so far this year (counting RRIF and LIF minimums still to come) until
you're level, then from both; *By balance* shares each draw by your registered balances; *One after another* empties
each account in turn. Gross withdrawals are levelled, before tax withheld.

### Top up the cash-flow account {#top-up}

When the accounts above cover what the cash-flow account can't pay. *Each day* draws on a payment's day for that day's.
*Once a month* draws on the month's first payment day for the month: what leaves the cash-flow account that month
(bills, tax, transfers out), less what reaches it (pay, benefits) and what it holds, kept there until it's paid. That's
fewer, larger withdrawals: an RRSP's withholding goes by the size of each, and money waiting in cash doesn't grow. A day
still short (pay later or smaller than its bills) draws for itself.

### Conversions

*Becomes a RRIF* (an RRSP's details) is when: an age, a date, a retirement, a pension's start, another account's
conversion; it converts on December 31 of that year (the year has no RRIF minimum: what's drawn that year is the RRSP's,
withheld on as a lump sum, and contributions still go in) and is a RRIF from the next; empty as late as allowed (the end
of the year the owner turns 71). Each RRSP's and LIRA's row in the order says the date it converts on in the last run
(*the latest allowed* when it's left empty), or that the owner dies first (an account doesn't convert in the year its
owner dies). Converting one smaller account at 64 makes its withdrawals from 65 pension income (the pension credit, and
splitting) while the rest stays in RRSPs; to convert part of an account, enter it as two. A LIRA's *Becomes a LIF* and
what's unlocked to an RRSP (the most allowed, or a share of the balance, moved on the conversion's December 31) are set
the same way. To take a LIF's yearly maximum, add a transfer from it of the *LIF maximum* (Budget), e.g. each December
31 into chequing; a *LIF minimum* transfer before it pays the minimum first, not withheld on. An RRSP that was a RRIF
before the plan starts can be a *Qualifying fund* (Income Tax Regulations s. 7308(2)): one set up before 1993 that has
taken nothing since but from another such fund, whose minimum at 71 is s. 7308(3)'s 1/19 rather than
{ref registered/rrif-minimum-rates.json:rates.71 as=percent}.

### Taxable income targets

A band for a person's taxable income, one row per span of years (*From*, *Until*). *Floor*: each December, money is
drawn from the target's *Tops up from* list (the person's RRSPs, RRIFs and LIFs by default; a corporation paying them
dividends can be added and moved above) until their taxable income reaches it, e.g. the top of the first federal bracket
({ref tax/personal/{year}/federal.json:brackets[1].from as=dollars} in 2026), using up low-tax years before CPP and OAS;
it can go to a TFSA with room. *Ceiling*: when a shortfall is covered, RRSP and RRIF draws stop at it and other accounts
pay the rest, e.g. the OAS recovery threshold. The list offers each tax band's top, with the rates below and above it:
that's this year's figure, grown with inflation after. *Floor is* and *Ceiling is* can instead follow a table each year:
the *OAS recovery threshold*, the *top of a federal bracket* (1, the first), or of a bracket in the person's province
that year, indexed as each government indexes them.

### Household GIS ceiling

Holds RRSP and RRIF draws for shortfalls under a combined household GIS income ceiling (excluding OAS) from *From* to
*Until*; other sources (such as TFSAs and non-registered accounts) cover the rest, while forced RRIF minimums still
apply. *Ceiling is* defaults to the *GIS threshold* (the year's GIS cut-off for the household: alone, a couple both on
OAS, or a couple with one on OAS) or can be set to a fixed amount.

### RRSP deductions held for later

An RRSP contribution can be deducted in any later year (Schedule 7), and a deduction saves tax at the rate of the year
it's claimed. Without a row, each year deducts what saves tax: all it can while a dollar more still lowers the
household's tax. A row holds a person's deduction, from *From* to *Until*, to what brings their taxable income down to
an amount, e.g. the top of the first federal bracket, and carries the rest forward to a year taxed higher. *Down to* can
follow a table each year, as an income target's floor can. A final return deducts all it can. Optimize can search how
far to hold it.

## Fields

- `Drawdown.split`: how a draw is shared between the owners of the registered accounts: IN_ORDER, EQUALIZE (each dollar
  from the owner with the lowest income so far this year until incomes are level, then evenly) or PROPORTIONAL (shared
  by the owners' drawable balances).
- `Drawdown.spousalAttribution`: whether a spousal RRSP is drawn while its withdrawals would still be attributed to the
  contributor; AVOID holds it until January 1 of its first attribution-free year (RRIF minimums are paid regardless).
- `Drawdown.topUp`: when the funding sources top the cash-flow account up for what it can't pay: on each payment's day
  (DAILY), or on a month's first payment day for the month's (MONTHLY).
- `FundingEntry.Dividends.pool`: the pool of the corporation's dividends it draws: its capital dividend account, or the
  dividends that recover its eligible or non-eligible refundable tax.
- `FundingEntry.Debt.debtId`: the revolving household credit facility (`LINE_OF_CREDIT`, `PORTFOLIO_LINE_OF_CREDIT`, or
  `HELOC`) to draw from when covering shortfalls.
- `LifConversionRule.unlockSmallBalance`: once the owner is old enough and all their locked-in money in the jurisdiction
  is under its threshold, it all comes out on January 1.
- `LifConversionRule.unlockOnNonResidency`: once the owner has been a non-resident long enough as the account's pension
  law asks, its withdrawals (nonResidencyWithdrawal) are taken each January 1.
- `LifConversionRule.nonResidencyWithdrawal`: what is withdrawn, taxable, each January 1 on non-residency unlocking;
  empty, all of the account.
- `LifConversionRule.shortenedLifeExpectancyWithdrawal`: what is withdrawn, taxable, each January 1 from the year a
  physician states the owner's life expectancy is shortened; empty, all of the account.
- `RrifConversionRule.useYoungerSpouseAge`: base the RRIF minimums on the younger spouse's age (an election made when
  the RRIF is set up), so less must come out each year; ignored without a spouse or when the owner is the younger.
- `RrifConversionRule.qualifyingFund`: it is a qualifying retirement income fund (entered into before 1993 and taking
  nothing since but from another qualifying fund), whose prescribed factors differ; only for a RRIF set up by the start.
- `OneTimeUnlock.Fixed.share`: the share of the LIRA's balance that moves tax-free to the RRSP (0 to 1), never more than
  the jurisdiction's one-time limit.
