---
title: "Estate freeze"
order: 19
---

Tick *Estate freeze* in a corporation's details to try one: its section, below the shareholders, holds its date, value
and new common shares. It takes effect on the first January 1 on or after *Freezes* (a date or an event). From then the
holders of its growth shares hold preferred shares redeemable for the frozen value instead (an appraisal; empty: what
they'd get if it wound up at the end of the year before), and the new common shares listed take the growth after
(usually children, for a nominal amount). Leave the list empty and each dependant subscribes for
{source "the plan's nominal subscription (Corporation.Freeze.nominalSubscription)": 100} shares for
{source "the plan's nominal subscription (Corporation.Freeze.nominalSubscription)": $100} (a warning says so); a plan
with no dependants has to name someone. The preferred shares vote, and the new common shares do, for association,
connection, affiliation and TOSI's excluded shares, unless the frozen shares are *non-voting*; like a preferred class,
it can give their terms for a specified class (see [Share classes](../planning/corp-shares.md)), but for the day they
were issued: the freeze's day.

### Wasting or classic

Set on Strategy (click the corporation, *After its freeze*). *Wasting*: the payments redeem the freezor's preferred
shares, so the frozen value and the tax at death fall with each one, paced by *Redeem at most* a year (in start-date
dollars) and *Keep at least* (shares never redeemed, to keep their votes). On each redemption, the frozen shares'
paid-up capital (inherited under s. 86(2.1)(a) from the exchanged growth shares' *Paid-up capital*) comes back tax-free
up to their prorated share, only the rest is a s. 84(3) deemed dividend, and any difference between the tax-free paid-up
capital returned (s. 54(j) proceeds) and prorated adjusted cost base is a capital gain or loss (losses denied and added
to remaining shares' cost base under s. 40(3.6) while still affiliated). *Classic*: dividends, the shares held at the
frozen value until death, usually capped at a rate of it a year (*Dividends at most*). In both cases the remaining
frozen value falls only when shares are redeemed, while only ordinary (not s. 84(3) deemed) dividends offset corporate
attribution's deemed interest.

### Results

The Overview shows each freeze's value, what was redeemed and what's left; the Corporations view shows them year by
year. Optimize can search when and how to freeze.

### Attribution

New shares to a spouse or a child under 18 bring in the corporate attribution rule (below), on the frozen value still
unredeemed.

## Fields

- `Corporation.Freeze.value`: the appraisal the growth shares are exchanged at; empty, what they'd get at the end of the
  year before if the corporation wound up then, which a freeze in the plan's first year can't use.
- `Corporation.Freeze.nonVoting`: the frozen shares carry no vote (ITA s. 256(1.1)(b)); their value still counts.
- `Corporation.Freeze.specifiedClassTerms`: the frozen shares' terms as s. 256(1.1) reads them, as a preferred class's
  but for the issue date, which is the freeze's day; left out, they aren't a specified class's.
- `Corporation.Freeze.NewShares.holderId`: who receives the new common shares: a person, a dependant or a trust in the
  plan.
- `Corporation.Freeze.NewShares.shares`: the number of new common shares.
- `Corporation.Freeze.NewShares.adjustedCostBase`: the holder's adjusted cost base in them (a nominal subscription),
  paid into the corporation's cash on the freeze's day: from the household's cash-flow account when the holder is a
  taxpayer, else from money outside the plan.
- `Corporation.Freeze.NewShares.sharesElectedOutOfSpousalRollover`: of these new shares held at the holder's death, how
  many the legal representative elects to have taxed at their value instead of rolled to the spouse at cost (ITA s.
  70(6.2), see [Share classes](../planning/corp-shares.md)). Empty: none.
- `Corporation.FreezePayouts.Wasting.redeemUpTo`: the most redeemed from the freezors' preferred shares in a year, in
  start-date dollars, grown by `growth`; empty, no limit.
- `Corporation.FreezePayouts.Wasting.keepFrozen`: the frozen value kept in the shares, e.g. to keep their votes; empty,
  none kept.
- `Corporation.FreezePayouts.Classic.dividendRate`: the most the household's dividends from the corporation pay a
  freezor in a year, this rate of their frozen value; empty, no limit.
- `EstateFreeze.years`: the years whose January 1 the search tries the freeze on.
