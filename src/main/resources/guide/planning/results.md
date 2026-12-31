---
title: "Results"
order: 25
operations:
  - plan-amounts
---

### Overview

The outcome first: whether the money lasts to the end (or the first year it falls short, and by how much in all) beside
what goes *to heirs*: the after-tax estate (what the last estate keeps after the tax at death and probate) and the
family's shares (dependants' shares of the corporations, outside the estate), the one number to compare plans by. Then
the lifetime totals (spending, tax, CPP, OAS and child benefits; the tax owed at a death is the estate's, not paid in
the plan) and three snapshots: *Today*, *Retirement* (when you're both retired, at the nearest year end) and *End of
plan*, each with total net worth (household, corporations, estates and property) and without property (accounts,
corporations and estates: what can be spent). The household's is its accounts less the tax it still owes (a refund due
adds), as a corporation's net assets are its cash and investments less its own; property is at market value. An estate's
card shows what passed under each will and outside it (to a named beneficiary or a joint owner) and its probate. Then a
card for each death's estate (what passed under each will and outside it, probate, the real estate gain and, at the last
death, the private-company shares and the way to take them out that leaves the heirs the most: see
[Shares at death](../estate/shares-at-death.md)), one for each freeze, the life events (each with the ages on its date
of the people it's about), and charts (click one to enlarge it).

### Years

A row per year: income, spending (and the part the corporations paid), each person's tax and how it was paid (withheld,
instalments, last year's balance, owing at year end), the tax at a death, and the balances. Click a year for its detail:
each person's return by line (with a rights or things return in a year of death), the accounts and the dividends
received. Under it, where the money came from and the tax each year, and with income targets each person's taxable
income against the floor and ceiling that applied.

*Income* is gross salary, dividends, CPP and OAS; *CPP+OAS* what CPP, OAS and the GIS paid; the child benefits (the
Canada child benefit with the child disability benefit, and the province's) and the GST/HST and provincial sales tax
credits aren't taxable; *CPP/EI* is what was deducted from pay, and *Dividends* every dividend received, of any type
(the detail splits them by type and payer). *Drawdown* is what was drawn from other accounts or corporations because the
paying account ran short; *Fill* what fill rules withdrew on December 31. Tax is *withheld* at source (from pay, and
from RRSP and RRIF withdrawals) or paid by quarterly *instalments*; *Settled* is last year's balance, paid on April 30
(a refund negative; in the last year, this year's), and *Owing* the balance at the year end, settled next April 30. The
OAS recovery tax is in the tax, and its column is all of it, what it took back of the GIS and the Allowance included.
*Tax at death* is owed by the estate and is in the tax and owing columns: the final return's tax on the private-company
shares' gain and on real estate other than the principal residence, the estate's own T3 on a wind-up's dividends, and a
loss found superficial once the last year was settled (a corporation's purchase), the returns reworked. *Net worth* is
your accounts, with what the corporations owe you (shareholder loans) and less what you owe them; *Corporate* is the
corporations' net assets before the tax to take them out, *Estates* what an estate holding a deceased's shares for heirs
in the plan was paid for them on its wind-up less their tax at the death (from the year after the death, not growing,
with the policy claims it receives), and *Combined* all three; property is reported on its own.

A year's return by line: the taxable half of the net gains (line 12700), dividends grossed up (line 12000), split income
(line 23200, taxed at the top rate less the dividend credit), the RRSP deduction (line 20800), carrying charges (line
22100), foreign tax deducted (line 23200: what's above
{ref tax/personal/{year}/federal.json:foreignTaxCredit.propertyIncomeLimitRate as=percent} of the foreign income, and
what the credits can't use), losses of other years deducted (lines 25200 and 25300) and those left, the dividend,
donation and foreign tax credits (federal and provincial; T2209), medical expenses claimed (line 33099), the spouse
amount (line 30300), the amounts transferred from a spouse, minimum tax above regular tax (T691, in the tax) and that
recovered from earlier years, losses carried back (T1A) with the tax they give back, and a rights or things return:
salary owed at death, filed separately with its own credits (ITA s. 70(2)). Capital dividends received are tax-free,
from the payer's capital dividend account.

### Spending

Expenses and transfers by group, year by year; *Columns* shows the items within a group, and *Corporations* the part of
a group the corporations pay, directly or by reimbursing you.

### Accounts, Room and Corporations

Each account year by year (with the gain taxed at a death, and "Rolled over" or "Taxed" at it), TFSA and RRSP room (with
any over-contribution tax), and each corporation's tax, notional accounts (closing balances) and net assets. A
corporation's assets are shown before the personal tax on taking them out. Room is each person's, shared across their
accounts: see [Room and last year's return](../planning/room.md). A later year's tables are estimated, indexed with the
plan's inflation.

An account's *Income* is its interest and its holdings' distributions (net of foreign tax), and *Growth* the change in
value without it. Cash deposits are what came in and withdrawals what went out; an investment account's withdrawals are
what was sold and distributions paid out to the cash-flow account (`PAY_OUT`). When an investment account holds
in-account cash (via `SummaryHoldings.cashBalance` or a `CASH` holding in `ListedHoldings`), that cash is included in
the account's closing balance, earns interest at its own rate with no capital gain, and is drawn first on withdrawals
under summary cash or gain-ordered trading; when `distributions` is `TO_CASH`, distributions stay inside the account's
cash holding rather than being reinvested or reported as account withdrawals (and appear on the cash holding when
per-holding detail is returned). A shareholder loan is credited at the year end with the expenses it reimburses and
repaid tax-free. A RRIF or LIF shows its minimum and what was forced out; at the owner's death a registered account
rolls over tax-free to a surviving spouse's RRSP or, with none, is income on the final return, and a non-registered
account's gain is taxed as if sold (unless it passes to a spouse). A non-registered account's cost base falls by sales
and by return of capital past it; its realized gains split into gains realized on purpose (sold and bought back), losses
harvested (sold below cost and switched to a similar fund) and the holdings' distributed gains.

Room: a TFSA's new room is the year's limit plus last year's withdrawals, added January 1; its deposits use it up; an
excess pays {ref registered/tfsa.json:rules.overContributionTax.perMonthRate as=percent} a month on the highest excess
while it lasts. An RRSP's new room is {ref registered/rrsp.json:rules.deductionLimit.earnedIncomeRate as=percent} of
last year's earned income, up to the dollar limit; its deposits (their RRSPs, group RRSP and the spousal RRSPs they
fund) use it up, are deducted on that year's return or carried forward to a later one. *Room remaining* is what's still
unused at the year end, marked when it's over the limit (for an RRSP, past the
{ref registered/rrsp.json:rules.overContribution.buffer as=dollars} buffer).

A corporation's *Expenses* are the household expenses it pays; *Investment* its interest, foreign income and dividends
(reinvested, held in in-account cash under `TO_CASH`, or paid out to its cash-flow account under `PAY_OUT`); *Received*
the dividends from corporations it holds; its net tax is after the dividend refund; *Net assets* what it holds (cash,
in-account cash, and investments) less what it owes (tax, shareholder loans): its value to its shareholders, before the
tax to take it out. With a freeze, *Frozen* is the freezors' preferred shares still outstanding at the year end (what
they're redeemable for) and *Redeemed* what its payments to the family have redeemed of them so far. A year's detail
shows its tax by the return's lines and where each notional account's additions came from (see
[How a corporation is taxed](../planning/corporate-parts.md)); one that closes settles the rest of its year's tax on
December 31 (a refund negative).

### Dependants

When a plan includes dependants, a scope switcher at the top of **Results** lets you switch between *Household* (all
taxpayers) and any individual dependant (showing their role, age span, and closing owned-account balance). Selecting a
dependant opens a dedicated four-tab drill-down:

- *Overview*: KPI tiles (*Closing accounts* split across cash, registered, and non-registered; *Deposits & gifts*;
  *Dividends & trust*; and *Lifetime tax paid* with total income), stacked account-balance and annual cash-flow charts,
  *Accounts & holdings* (owned accounts, beneficiary RESPs marked as beneficiary or shared, and corporate
  shareholdings), and cumulative *Key cash flows*.
- *Years*: year-by-year deposits, withdrawals, growth, dividends, trust distributions, income, tax paid, and closing
  balances by category, filterable by *All years*, *Under 18*, and *18+ Adult* (with an *Age 18* badge).
- *Accounts*: year-end closing balances for each owned account and beneficiary RESP; the total column sums owned
  accounts only (labeled *Total owned* when parent-owned beneficiary RESPs are also shown).
- *Tax & Dividends*: annual personal return figures (total income, taxable income, federal, provincial, and total tax)
  and dividends received (eligible, non-eligible, and capital).

In the projection API response, each year's `HouseholdYear.dependants` (`years[].household.dependants[dependantId]`)
rolls up the dependant's owned-account opening and closing balances (`cash`, `registered`, `nonRegistered`, `closing`),
flows (`deposits`, `withdrawals`, `growth`, `accountIncome`, `dividends`, `trustDistributions`, `totalDistributions`),
return `income`, and `tax` (in both nominal and real dollars, alongside `dependantTaxes` and `dividends`), and
`PlanTotals.dependants` (`summary.totals.dependants[dependantId]`) reports plan-end closing balances and cumulative
lifetime flows.

### Warnings

What the plan filled in or couldn't do (an account added, a deposit refused, a dividend not paid).
