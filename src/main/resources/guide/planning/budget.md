---
title: "Expenses and transfers"
order: 13
operations:
  - budget-summary
---

### Expenses

Money that leaves the plan: an amount per payment and its frequency, with optional dates. *Amount is* a fixed amount or
the *Balance* (`BALANCE`) of *Paid from*, spending all that account can give on each payment date (a cash account's
above its minimum, investments sold whole with gains realized, a registered plan's after withholding; locked-in accounts
are not allowed). A *Balance* expense requires *Paid from*, is never scaled by the age schedule or survivor factor, and
cannot be combined with *inKind*, *schoolCost*, *carryingChargeFor*, *paidBy*, or *businessPart*; group shares do not
apply to it. A year of bank and credit card statements gives realistic amounts. An *age schedule* (e.g. `75-84:0.5`)
tapers fixed spending; the *survivor factor* reduces it after the first death. *Paid from* is the account it's paid from
(empty: the cash-flow account); one that runs short on a fixed expense is topped up from the cash-flow account, then
from the others in Strategy's order.

### Tax credit

The credit paying it is claimed for, at most one. *Medical expense*: eligible medical expenses (prescriptions, dental,
health premiums paid out of pocket), naming who they are for (*For*) and optional attendant-care/nursing-home kind or
care/supervision flag; for a couple, reassignable medical expenses (for either spouse or a shared dependant) are
assigned to whichever spouse minimizes combined household tax less refundable credits (splitting attendant care above
the per-payer cap when that saves tax, and keeping the paying-account split — half each from a joint account, largest
remainder at the cent, or surviving holder after a death — on a tie or for non-reassignable expenses); leave it out to
estimate tax on the high side. *Donation*: gifts to registered charities, claimed by whichever spouse saves more, up to
{ref tax/personal/{year}/federal.json:credits.donations.netIncomeLimitShare as=percent} of net income (all of it in the
year of death and the year before); the rest is carried forward five years, oldest first (a warning shows any that
expire). What the year of a death leaves of the deceased's own gifts goes back to the year before, as much as its tax
can use, and its refund comes with the final return's balance. *Rent for your home* and *Property tax for your home*:
what the household pays for its principal residence (rent without meals or board; the municipal and school taxes on a
home it owns), which the province's credits on a home read the next July: in Ontario the provincial energy and property
tax credit and Northern Ontario energy credit, on {ref benefits/credit/{year}/on.json:rentShare as=percent} of the rent
and all of the property tax under provincial tax law. A year's amounts are taken as the first taxpayer's alive at its
end (of a couple, the credits read both of theirs together); only what the household pays counts, not a corporation's
share.

::: api

In the request, setting `inKind` on a donation whose `fromAccountId` is a non-registered account transfers publicly
traded securities directly to the charity up to the gift's amount (any shortfall paid in cash): positive gains carry
{source "ITA s. 38(a.1)": 0%} regular taxable capital gain (with
{ref tax/personal/{year}/federal.json:minimumTax.giftedSecuritiesInclusionRate as=percent} included for minimum tax, and
{source "ITA s. 89(1) \"capital dividend account\" (a)": 100%} credited to a corporation's capital dividend account on
the gift's date), capital losses remain regular allowable capital losses, and the full fair market value is claimed as a
donation.

:::

### Child care

A *Tax credit* choice: what the household pays for a named dependant's care (*For*: daycare, a babysitter, day camp) so
its parents can work. The lower income of a couple deducts it (line 21400), up to two thirds of their salary and the
children's yearly limits (more for a child under 7 or with the disability credit); the higher income only for weeks the
other couldn't look after them. When their incomes are equal, tick *Elected the higher income* for the one they choose,
or neither deducts it.

### Given by

For a donation, who gives it. *The household*: a spouse's gifts count on either return, so the couple's are claimed
together. A person: the same while they're married; given after they separate, or in a year they have no spouse while
the plan's other person files, only their own return claims it. Where the plan's two people may not be spouses on a day
it's given (before their union, after its end), name the person: the household is refused then. In the year of their
death, a gift naming them (or, with no spouse, naming no one) is theirs: the part their final return can't use may go
back to the year before. A couple's gift naming no one stays the survivor's to claim.

### Carrying charge

Interest on money borrowed to invest in a non-registered account, or that account's investment counsel fees (not a
TFSA's or an RRSP's): pick the account under *Carrying charge for*. Its holders deduct it from their income (line
22100), by their shares of a joint account, as a corporation deducts what it spends to earn its investment income.

### Paid by a corporation

An expense your corporation pays part or all of: see [Expenses and shareholder loans](../planning/corp-expenses.md).

### Transfers

Money moved between accounts of the same owner: regular saving, TFSA and RRSP contributions, or a corporation's cash
into its investments. Money moves between owners only as pay, dividends or loan repayments (between corporations, as
dividends or scheduled `interCorporateLoans` on the **Businesses** view). A transfer moves only what its source (and,
short, the other accounts) can fund; the rest isn't moved and isn't a shortfall. Into a TFSA or RRSP it uses room, and
RRSP contributions are deducted; from one of your TFSAs to another, from one of your RRSPs to another of yours (your own
too) or to your RRIF, or from one of your RRIFs to another, it moves directly, from that account alone: no room used,
nothing taxed or withheld (a RRIF keeps what's left of the year's minimum). A spousal RRSP's moves directly into any of
its owner's RRSPs or RRIFs, and the plan it moves into becomes a spousal plan of that spouse: what it pays out from then
is taxed to them as a spousal RRSP's is, and held as theirs are. *Amount is* a fixed amount; the *TFSA dollar limit*,
each year's ({ref registered/tfsa.json:annualLimit.2026 as=dollars} in 2026, then indexed and rounded to
{ref registered/tfsa.json:rules.indexing.roundTo as=dollars} as CRA does), spread over the year's payments: monthly, a
twelfth each; from October, three that pay it all (into a TFSA it's the year's new room; into another account, saving up
for January, it's just the figure); *TFSA room*, into a TFSA: all the room open (carry-forward and last year's
withdrawals included), each payment the room left over the year's payments left; *RRSP room*, into an RRSP: your
deduction limit with this year's new room, less contributions not yet deducted, the same way, or *RRSP new room*, only
this year's new room spread over the year's payments (room is never more than the From account has: nothing else tops it
up); *RRIF minimum*, from an RRSP once it's a RRIF, what's left of the year's minimum, not withheld on; *LIF minimum* or
*LIF maximum*, from a LIRA or LIF, the year's (the minimum not withheld on; the maximum withdrawn in full, the tax
withheld on it out of what it pays); or the *Balance*: all the From account can give on the day, a cash account's above
its minimum (a monthly balance from chequing to savings sweeps the surplus), investments sold whole (their gains
realized), an RRSP or RRIF after withholding; or *Child benefits* (`CHILD_BENEFITS`), into a child dependant's account:
any un-transferred child benefits received for that child, funded by the child so exempt from minor attribution (ITA s.
74.1(2)). A locked-in account's balance can't be moved. An empty *From account* is the cash-flow account of the *To
account*'s owner (the household's, or the corporation's).

### Groups

Each list is grouped by its rows' *Group* (a label of your own, e.g. Home), each group's header with its items, what
they come to in a year and what's paid once; click a header to fold it.

### Notes

Anything worth remembering about a row, kept with the plan, not used in the projection.

## Fields

- `Budget.survivorFactor`: the fraction of recurring spending that continues once one of a couple has died (e.g. 0.7);
  expenses can override it, and SINGLE expenses are never reduced.
- `Expense.amount`: per payment, a `FIXED` amount grown as chosen or `BALANCE` (requiring `fromAccountId`, not
  locked-in, and incompatible with `inKind`, `schoolCost`, `carryingChargeFor`, `paidBy`, and `businessPart`) to spend
  all `fromAccountId` can give on the payment date without age-schedule or survivor-factor scaling.
- `Expense.frequency`: how often it is paid.
- `Expense.credit`: the credit it is claimed for, at most one: a medical expense, a gift to a registered charity, child
  care, or the rent or property tax of the principal residence; empty, none.
- `Expense.schoolCost`: marks a post-secondary school expense for a named `CHILD` dependant (`forPersonId`, with no
  `credit`) so it draws from that student's live RESP(s) first (EAPs before contributions) before household cash.
- `Expense.inKind`: whether a donation transfers publicly traded securities in-kind from a non-registered account in
  `fromAccountId` (ITA s. 38(a.1)), carrying {source "ITA s. 38(a.1)": 0%} regular capital gain on appreciated holdings
  ({ref tax/personal/{year}/federal.json:minimumTax.giftedSecuritiesInclusionRate as=percent} for minimum tax,
  {source "ITA s. 89(1) \"capital dividend account\" (a)": 100%} to corporate CDA on the payment date) and full fair
  market value into donations.
- `Expense.medicalKind`: the kind of medical expense (general, attendant care up to the cap keeping the disability
  credit, or attendant/nursing home care barring the disability credit); defaults to general.
- `Expense.careOrSupervision`: whether a general medical expense is for care or supervision of a child under 18 (ITA s.
  118.3(1) C(a)(ii)(A)).
- `Expense.survivorFactor`: overrides the budget's survivor factor for this expense (0 to 1), e.g. travel 0.5, housing
  1; ignored for SINGLE; empty, the budget's.
- `Expense.group`: a label that groups rows in the plan's views and matches `Budget.groupShares`.
- `GroupShare.group`: the expense group (`Expense.group`) the corporate share applies to for expenses without their own
  `paidBy`.
- `Expense.notes`: anything worth remembering about it, kept with the plan; not used in the projection.
- `Expense.PaidBy.share`: the share of the expense the corporation pays (0 to 1), e.g. a phone used partly for the
  business.
- `Expense.PaidBy.method`: whether the corporation pays it on each date, or the household pays it and is reimbursed
  through a shareholder loan.
- `Expense.PaidBy.category`: what its share is to the corporation for tax (`CONVENTION` deducts from business income for
  up to two conventions per taxation year under ITA s. 20(10), sharing the cap with corporate `runningCosts`).
- `Expense.PaidBy.deductibleFrom`: the income it is deducted from; empty, its business income while its business runs,
  else its investment income.
- `Expense.PaidBy.taxableBenefitAs`: how a taxable benefit is taxed, as an employee's or a shareholder's; empty, an
  employee's when the corporation pays them a salary, else a shareholder's.
- `Expense.BusinessPart.businessId`: the sole proprietorship (`businesses[]`) this household expense's business share is
  deducted against on Form T2125.
- `Expense.BusinessPart.share`: the share of the household expense attributable to the business (greater than 0 and at
  most 1).
- `Expense.BusinessPart.category`: what the business share is for Form T2125 deductibility (meals at the ITA s. 67.1
  share, up to two `CONVENTION` events per business per calendar year under s. 20(10), other expenses on line 9270).
- `Expense.BusinessPart.workSpaceInHome`: whether the business share is a business-use-of-home expense under ITA s.
  18(12), routed to Form T2125 Part 7 (line 9945) with any excess carried forward (line 7O).
- `Transfer.frequency`: how often it is made.
- `Transfer.rrspWithdrawal`: when set, withdraws from the source RRSP tax-free under the Home Buyers' Plan (ITA s.
  146.01) or Lifelong Learning Plan (ITA s. 146.02), opening or adding to the holder's participation period and carrying
  its repayments.
- `Transfer.group`: a label that groups rows in the plan's views; not used in the projection.
- `Transfer.notes`: anything worth remembering about it, kept with the plan; not used in the projection.
- `ScheduleSegment.fromAge`: the age the segment starts at.
- `ScheduleSegment.toAge`: the age the segment ends at; empty, for life.
- `ScheduleSegment.factor`: the multiple of the base amount it pays in the segment (0 to 10), e.g. 1.5 for
  {example   150%}.
