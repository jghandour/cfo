---
title: "Expenses and shareholder loans"
order: 16
---

### Paid by a corporation

A budget expense can be *Paid by* a corporation: it pays its share (*Corporation's share*, e.g. a phone's business use)
and you pay the rest. *What it is to the corporation* decides how much it deducts, as on the T2's Schedule 1: a business
or investment expense in full, so it costs less than paying it from salary or dividends; meals and entertainment only
{ref tax/corporate/{year}/federal.json:mealsAndEntertainmentDeductibleShare as=percent} (ITA s. 67.1), but in full for a
staff event open to all (up to six a year), meals billed to a client, a charity's fundraiser or a remote work site, and
long-haul truck drivers' meals
{ref tax/corporate/{year}/federal.json:longHaulTruckDriverMealsDeductibleShare as=percent}; club dues, fines and
penalties, premiums on a policy it owns, and anything else not spent to earn its income, none. It's deducted from its
business income while its business runs, else from its investment income (*Deducted from* chooses). Use this only for
genuine business costs or things the corporation owns: a personal cost it pays is a taxable benefit to you (*Taxable
benefit to*): a shareholder benefit isn't deductible; an employee benefit is, with CPP on it through your salary.
*Benefit as* says which; left empty, an employee's if the corporation pays them a salary, else a shareholder's. A gift
to charity it pays is its own donation, deducted up to
{ref tax/corporate/{year}/federal.json:donations.netIncomeLimitShare as=percent} of its net income. Once the corporation
closes you pay it all, from the day after its closing, and so too once an estate winds it up (the day after the year of
its shareholder's death, where no one inherits the shares). To stop at retirement, *Duplicate* the row and end the
corporation's at the event, the copy starting there without *Paid by*.

::: api

When a corporate donation is paid direct in full (`share` 1, `method` `DIRECT`) from one of the corporation's own
non-registered accounts (`fromAccountId`) with `inKind` set in the request, appreciated securities leave directly to the
charity with {source "ITA s. 38(a.1)": 0%} taxable capital gain and
{source "ITA s. 89(1) \"capital dividend account\" (a)": 100%} added to the capital dividend account on the payment
date.

:::

### Reimbursed

Many owner-managers pay home and car costs personally and bill the business share after the year end. *How it pays*:
Reimbursed has you pay it all; the corporation deducts its share that year and credits it to your shareholder loan
account at the year end ("Due to shareholder"). The expense is reimbursed to the owner of its *Paid from* account.

### Shareholder loan

An account of the corporation (type Shareholder loan, owed to you, its balance from the last balance sheet). *Scheduled*
repays each year end's balance tax-free to your chequing *Repaid after (months)* later (6 by default). *On demand*
repays it only when your household needs cash, from its place in the funding order, up to what it owed at the start of
the year. A corporation repays no more in a year than it has; what's left waits, with a warning, and at your death it's
repaid as far as it can. The loan counts in your net worth and comes off the corporation's net assets.

### Due from shareholder

What you owe the corporation, from its last balance sheet ("Due from shareholder"), lent before the plan starts,
interest-free. List its *Advances*, each with the *year* it was lent (left without a *Lent on* date, it is owed at the
start), and your *Repayments*, each with its date, paid from your chequing account; each repays the oldest part first
(CRA Folio S3-F1-C1 ¶1.81), unless the facts show which part it's for: give that advance a *Name for repayments* and the
repayment *Repays the advance* (a part lent by the repayment's day; a new advance of a series may be named, ending it
first for the interest benefit, the oldest first for the deadline; a repayment of a series may name one too). It repays
that part first, but only what's still actually owed of it (what a repayment of a series repaid of it stays owed for the
deadline), and the rest the others, the oldest first. A part the corporation lends you during the plan has its *Lent on*
date (after the start, in its year): it's paid into your chequing account that day and owed from then. A repayment you
fund by borrowing from the corporation again (a bank loan repaid from a new advance) is part of a series (ITA s.
15(2.6)): tick *Made as part of a series* on it and *Lent as part of a series* on the new advance (the new advance dated
within the plan, before the repayment or after it, and by your death or the corporation's closing, or the repayment is
refused: it's part of a series only with the loans that make it; the new advance replaces what the repayment repaid, no
more and no less, so split any rest into an ordinary advance or repayment); the money moves as paid and lent, but the
repayment doesn't count by the deadline (the interest benefit, s. 80.4(2), still follows what's actually owed: the
repayment ends the part it names first, else the oldest, and the new advance is a debt of its own, never income, bearing
the benefit from its day until a later repayment ends it). A repayment set off against a dividend or salary the
corporation pays you that day names it as *Set off against* (a salary or dividend of yours that it pays): the income is
paid and taxed in full, and the repayment comes out of the account it's paid into that day rather than your chequing
account, so you get what's left of it (a set-off of more than the payment repays the rest from that account). A dividend
declared on a share class has no id to name: an ordinary repayment that day gives the same tax, only the cash moving
through your chequing account. A set-off is never part of a series (CRA Folio S3-F1-C1 ¶1.86). A part repaid by December
31 of the year after it was lent isn't income, but while it's owed the interest it doesn't charge, at CRA's prescribed
rate, is (ITA s. 80.4(2)), less the interest you pay for the year by January 30 of the next (s. 80.4(2)(e)(i)): list the
*Interest paid*, each with the year it's for, its date and amount, paid from your chequing account to the corporation,
its interest income (taxed as interest on its cash is) for the year it's for, or the year paid if earlier (s. 12(3):
what's paid in January for the year before is that year's, owed to it at December 31; for a year before the plan, its
last return's, owed to it at the start until paid), and not deducted by you; after your death, your estate may pay the
interest for that year by January 30 of the next (s. 80.4(2)(e)(i) doesn't ask who pays), any other interest dated after
the debt's call refused. A part not repaid by then is income for the year it was lent (s. 15(2)): for a part lent during
the plan, the plan includes what you won't have repaid by then in that year's income (other income, line 13000), as
you'd file knowing your repayments; for one lent before the plan's first year whose deadline is still ahead, the plan
refuses it if it's still owed at the deadline, since it can't reassess that year, so enter a repayment by then. A part
whose deadline passed before the plan was income already: repaying it is deducted in the year you repay (s. 20(1)(j)).
What's still owed at your death, or when the corporation closes (or on December 31 before an estate winds it up), is
repaid that day: by a part's deadline, that repayment counts, so the part isn't income (its interest benefit runs to the
day before). It counts in the corporation's net assets and comes off yours.
