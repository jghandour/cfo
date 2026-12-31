---
title: "A family trust"
order: 21
---

Trusts (on the **Trusts** view, an optional Plan module) are inter vivos trusts holding a corporation's shares, a
discretionary family trust or an alter ego or joint trust: list the trust as a shareholder of a class (its id as the
*holder*), or as a freeze's new holder. Each year it files its own T3: what it keeps is taxed at the top rate, and what
it pays out is its beneficiaries' income, keeping its kind (dividends stay dividends, with their gross-up and credit).

### Trust type

The T3's type of trust. `INTER_VIVOS_TRUST` (the default): a family trust. `ALTER_EGO_TRUST`: one a taxpayer set up at
{source "ITA s. 104(4)(a)(iv)": 65} or older, after {source "ITA s. 104(4)(a)(ii.1)": 1999}, its income all theirs while
they live (they are its only beneficiary with an income interest). `JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST`: the
same, its income the settlor's and their spouse's or common-law partner's (the one they had when they set it up) until
the later of their deaths. Either takes the `EQUAL` allocation. Its shares are its own, not the settlor's: no final
return disposes of them and no probate is paid on them. Instead, at the end of the day the settlor dies (a joint trust:
the later death) the trust is deemed to sell its shares and investments at fair market value and buy them back, the gain
taxed on the T3 of its year ending that day (no minimum tax that year), due with the calendar year's T3; its 21-year day
counts from that death, not from its creation.

### Settlor

An alter ego or joint trust's: the taxpayer who set it up (another trust names none). Put their shares or investments in
at their cost, as the law moves them (no gain on the transfer): list the trust as the shareholder, or give it the
holdings, with the settlor's adjusted cost base. A trust created during the plan takes the shares on that day: before it
they're the settlor's. Before the death, a rollout goes to them only.

### Transfers

The non-registered accounts the trust is funded from (an alter ego or joint trust's, one its settlor holds, alone or
jointly), each with its day and amount: on the day the amount moves to the trust and becomes part of its investments, in
place of holdings of its own; the account stays in the plan with what's left. A later transfer, of the same account or
another, adds to the investments, each transfer's share of them kept apart. Each owner of a joint account transfers
their own share. To an alter ego or joint trust the settlor's share goes at its cost, with no gain on the settlor's
return; a co-owner's share, and every share given to a family trust, is a gift, taxed as a sale at its value on that
owner's return, the trust's cost that value. Where an owner is a beneficiary with a capital interest (an alter ego
trust's settlor too), their share may come back to them, so its income and gains are taxed to them (s. 75(2)) while the
trust pays and keeps them as its allocation says; what the trust buys with income it keeps isn't, nor an alter ego
trust's gain at the settlor's death, at the end of that day. Where the beneficiaries include an owner's spouse or a
child under 18 (a joint trust's spouse among them), what it pays them out of the income from that owner's share, and the
capital gains it pays a spouse, are taxed to the owner up to their share of the trust's (s. 74.3), on a slip in the
owner's name. Not covered: a joint account given to an alter ego or joint trust.

### Transfer: date

The day of the transfer, on or after the trust's creation and the plan's start; left out, the day the trust is created.

### Transfer: amount

How much of the account moves, at its value that day; left out, everything it holds then.

### Created

The day the trust was settled, as its T3 gives it (1972 or later; an older trust isn't covered): its 21-year day, when
it's deemed to sell all its shares at fair market value and buy them back, is {source "ITA s. 104(4)(b)": 21} years
after it, and every 21 years after that. The gain, the shares' value at the year end before (as a freeze values them)
less what they cost the trust, is taxed on that year's T3 and kept there; a warning gives the tax.

### Beneficiaries

People and dependants in the plan, and for a family trust the plan's corporations (a holding company). *Income* (on by
default): it pays out only to those with an interest in its income. *Capital* (on by default): an interest in its
capital, which matters where a contributor is one (the property could revert to them). *Interest value*: the fair market
value of their interest as a share of the trust's, for TOSI's related business test; left out, the trust's whole value
(the cautious reading).

### Allocation

`EQUAL` (the default): all of each dividend paid out, shared equally among the beneficiaries alive with an income
interest, dependants left out (what's paid to a dependant leaves the plan); `SHARES`: each beneficiary's share, the rest
kept; `KEEP`: nothing paid out. Where the trust pays interest on a loan, what it pays out is its dividends less the
year's interest, which it keeps to pay the lender. A corporation's part goes into its own cash the day the trust
receives the dividend, a funding dividend's too: the household draws enough for its own part, the corporation's leaving
it as a dependant's does. A corporation closing before December 31 is paid while it exists, but that year's payouts are
cash with no income: the trust can't designate them to it (it has no taxation year in which the trust's ends), so the
trust keeps their gross-up and credit. Optimize offers all to each taxpayer, then all to each corporation.

### Designated persons excluded

Tick it where the trust's deed bars a spouse, or a child under 18, from its income and capital while they are one: the
corporate attribution rule then doesn't count the trust's shares as theirs, and the trust pays them nothing meanwhile.
It bars people alone: a corporation that is a beneficiary is paid all the same, and a spouse or child holding its shares
counts the trust's shares as theirs; so does one who is a beneficiary and holds the corporation's shares otherwise,
directly or through a company (ITA s. 74.4(4)(a): the trust must be their only interest in it).

### Contributions

The property put in, with which the trust bought a corporation's shares: its id (each its own among the trust's: two
gifts alike in everything else are still two), who gave it (a taxpayer in the plan; left out, someone outside it, such
as a grandparent's settlement), the date, the amount and the corporation. A `GIFT` that can revert to its contributor
(they are a capital beneficiary) or whose recipients they decide (*Contributor determines recipients*, under *Advanced*:
a sole trustee's power or a veto, as the deed says) makes the income from it the contributor's (ITA s. 75(2));
otherwise, with the contributor's spouse a beneficiary, the spouse's income from it is the contributor's (s. 74.3). A
`LOAN` takes its *Interest rate* and (under *Advanced*) whether the interest is paid (*Interest paid each December 31*,
on by default: the trust pays it each December 31, the lender's interest income and the trust's deduction), whether one
of its main reasons was to split income (*Main reasons include income splitting*, on by default), and whether its rate
is what parties at arm's length would have agreed when it was made (*Interest at arm's length*, off by default: ITA s.
74.5(2)(a)(ii), s. 56(4.2)(a)(ii)). At CRA's prescribed rate on the day it's made
({ref tax/prescribed-rates.json:rates[83].rate as=percent} in 2026) or more, or at an arm's length rate, with the
interest paid, its income stays the beneficiaries'; below, a spouse's income from it is the lender's (s. 74.3), as is
another family member's where its main reasons were to split income (s. 56(4.1)). Dividends that are split income (TOSI)
stay the beneficiary's.

### Holdings

Its investments, entered as a summary on the *Transfers & Contributions* tab (or as listed investments in the plan file
with their yields, cost base and return): what it keeps is invested in them and what it pays (its tax, a loan's
interest) is sold out of them, their interest, dividends and gains on its T3, the 21-year day's deemed sale reaching
them too. What they earn is paid out by the allocation on December 31: interest as other income, dividends as dividends
and gains as gains in the beneficiaries' hands (their foreign income, and a loss, kept in the trust). A corporation of
beneficiary is paid its part into its chequing the same day, on a T3 slip in its name: the interest as its investment
income, the dividends designated to it as dividends from the payers it isn't connected with (deducted, Part IV tax at
{source "Income Tax Act s. 186(1)(a)": 38 1/3%}), the gains as its capital gain (half into its capital dividend
account). The dividends designated to it come off the trust's loss on the shares they were paid on, unless held
{source "Income Tax Act s. 112(3.32)(b)": 365} days with no more than {source "Income Tax Act s. 112(3.32)(a)": 5%} of a
class owned. Left out, its cash earns nothing.

### Instalments

How the trust pays its tax ahead, as a person chooses theirs (on the *Tax & Opening* tab): `AUTO` (the default), what
CRA's reminders ask, on March 15 and June 15 a quarter of its T3 tax two years before, on September 15 and December 15
half of what last year's exceeds half of that one's by, when either was over
{ref tax/personal/payments.json:instalments.threshold as=dollars} and the year's own is too (a year after a big one pays
half of it twice, the rest refunded); `QUARTERLY`, a quarter of last year's T3 tax each quarter; `NONE`, all of it 90
days after its year end.

### Last two T3s

For a trust created before the plan's first year, on the *Tax & Opening* tab: the instalment bases of its last T3 and of
the one before, one for each tax (*Last year federal (Part I)*, *Last year provincial*, *Year before federal (Part I)*,
*Year before provincial*; `partI`, the federal tax, line 47; `provincial`, the province's tax as its own Act takes it);
left out, nil. When either year's total is over {ref tax/personal/payments.json:instalments.threshold as=dollars}, and
the year's own is too, the plan's first year asks for instalments, each tax's worked on its own base, paid out of its
cash and investments (each later year's from the two before it); the rest of a year's tax is paid 90 days after its year
end. *Last T3 balance owing* (`balanceOwing`, line 78), negative for a refund, is paid out of (or into) its cash and
investments 90 days after that year's end, in the plan's first year. Under *Advanced*, *Minimum tax carryover*
(`minimumTaxCarryover`, e.g. `{"2024": 1500}`) records alternative minimum tax from earlier T3s not yet deducted by the
year it arose, each year one of its own before the plan's first (a year before the one it was created in is refused);
balances older than {ref tax/personal/{year}/federal.json:minimumTax.carryForwardYears} years expire unused with a
warning, and unexpired balances carry across years oldest first.

Also under *Advanced*, *Dividends on shares (stop-loss opening)* (`dividendsOnTheShares`, one row per corporation)
records what the trust received on its shares of a corporation before the plan's first year, per share held at the
start: the capital dividends it kept, the taxable dividends it kept or paid out to people, those it designated to a
corporation, partnership or trust, and life insurance capital dividends it designated to one, since it acquired them, or
since its last 21-year day before the plan, with that day's capital gain on each (`deemedDispositionGainPerShare`, nil
where it gave a loss; refused where no 21-year day fell before the plan). A freeze's new shares subscribed for after
that day take none of its gain. A loss on the shares in the plan (at a rollout at fair market value, a 21-year day or
their corporation's winding-up) comes down by them (s. 112(3.2), (3.3)) as by what it receives in the plan; left out,
none.

### Rollout

Left out, none: the trust keeps its shares, and its 21-year day's deemed sale is warned. Otherwise the day it
distributes its corporations' shares to beneficiaries with a capital interest, and each one's share of them (adding up
to at most 1, the rest kept; its investments stay its own). They pass at the trust's cost, no gain (ITA s. 107(2)), and
a rollout on or before the 21-year day leaves nothing for its deemed sale. Where a gift was ever held on s. 75(2)'s
terms, or the trust holds an account's investments whose owner is a capital beneficiary, they pass at their value
instead (s. 107(4.1)), but the part of them bought with what the beneficiary or their spouse gave, or someone since dead
did, the gain taxed in the trust, warned, or, where the gift was a plan taxpayer's, on their return (s. 75(2), the
21-year day's gain too). From its day the beneficiary holds them: a class dividend on them is paid to them, association,
TOSI and the corporate attribution rule read them as theirs, and at their death they're taxed on their value less the
trust's cost (or their value, where they passed at it). A freeze's new shares the trust took pass the same way, once the
freeze has taken effect, and a beneficiary holding growth shares on a freeze's day is one of its freezors; growth shares
a freezor receives after the freeze aren't frozen with the ones they froze.

A trust's shares count for association: each beneficiary is treated as owning all of them, so a corporation the trust
holds is associated with one a beneficiary controls, the small business limit shared. At the last death the trust's
shares stay the trust's, held for the family: what the heirs end up with counts them, as a dependant's, and its cash and
investments, less the tax it still owes.

Not covered: a trust's share of funding dividends, and an alter ego or joint trust set up during the plan (its
investments are its own from its creation).

## Fields

- `Trust.trustType`: the T3's type of trust: an inter vivos trust (code 300, such as a family trust), an alter ego trust
  or a joint spousal or common-law partner trust; left out, INTER_VIVOS_TRUST.
- `Trust.created`: the T3's date the trust was created: its 21-year day is 21 years after it, an alter ego or joint
  trust's 21 years after the death; no earlier than January 1, 1972.
- `Trust.designatedPersonsExcluded`: it pays them nothing meanwhile.
- `Trust.trusteeIds`: its trustees (the plan's people, or its `outsidePeople`), whose its shares are for association
  while they live (ITA s. 104(1)): a trustee holding the trust's shares of one corporation and controlling another
  associates them (s. 256(1)(b)). When the last of them dies, the estate trustees their will names
  (`Taxpayer.estateTrusteeIds`) act for the trust from the death where the province's trustee law has them do so; a will
  naming none, or a trustee outside the plan, leaves no one acting (the plan assumes no estate trustee a will doesn't
  name, a convention). Left out, none named, the trust alone owning its shares.
- `Trust.newTrusteeIds`: the new trustees appointed in place of the last of its `trusteeIds` to die (by the deed's
  nominee, the remaining trustees' representatives, or the trustee's will under provincial trustee law), each the plan's
  person or one of its `outsidePeople`, none of its `trusteeIds`. They act for the trust from that death (the plan takes
  no day of its own, a convention), in place of the last trustee's estate trustees; left out, none appointed.
- `Trust.instalments`: how it pays its tax by instalments, as a taxpayer chooses theirs; left out, AUTO.
- `Trust.Opening.instalmentBases`: last year's instalment bases, one for each tax, from its last T3: the prior-year
  option's, and with the year before's the no-calculation option's, tax by tax; their total its net tax owing.
- `Trust.Opening.instalmentBasesYearBefore`: the year before last's.
- `Trust.Opening.minimumTaxCarryover`: Schedule 12 line 89, alternative minimum tax from earlier T3s not yet deducted,
  keyed by origination taxation year; consumed oldest first across years and expired after seven years.
- `Trust.Opening.dividendsOnTheShares`: what it received on each of its shares of a corporation before the plan's first
  year, against a loss on them (s. 112(3.2), (3.3)): a corporation each, whose shares it holds; left out, none.
- `Trust.DividendsOnTheShares.capitalDividendsPerShare`: capital dividends it received and kept, a share (s.
  112(3.2)(a)(i)); left out, nil.
- `Trust.DividendsOnTheShares.taxableDividendsPerShare`: taxable dividends it kept or designated to an individual, a
  share (s. 112(3.2)(a)(ii)); left out, nil.
- `Trust.DividendsOnTheShares.designatedToCorporationsPartnershipsOrTrustsPerShare`: taxable dividends it designated
  under s. 104(19) to a corporation, partnership or trust, a share (s. 112(3.2)(b)(i)); left out, nil.
- `Trust.DividendsOnTheShares.lifeInsuranceCapitalDividendsDesignatedPerShare`: life insurance capital dividends it
  designated under s. 104(20) to a corporation, partnership or trust, a share (s. 112(3.2)(b)(ii)); left out, nil.
- `Trust.DividendsOnTheShares.deemedDispositionGainPerShare`: its capital gain on each share at its last 21-year day
  before the plan (s. 112(3.3)(a)(iii)(B)), the figures above then since that day; left out, nil.
- `Trust.Beneficiary.beneficiaryId`: the person in the plan (a taxpayer or a dependant) or the plan's corporation that
  is a beneficiary, each once. A corporation is paid as a person is, the dividends designated to it under s. 104(19) on
  its own return; it takes no part of its own dividends or of those of a corporation holding its shares, and
  corporations can't receive each other's dividends in a circle through trusts. Not covered: a corporation as a
  beneficiary of an alter ego or joint trust, or a rollout to one.
- `Trust.Beneficiary.income`: whether they have an interest in its income: what is paid out goes only to those with one.
- `Trust.Beneficiary.capital`: whether they have an interest in its capital: a contributor with one may have the
  property revert to them.
- `Trust.Beneficiary.interestValue`: the fair market value of their interest as a share of the trust's (0 to 1); left
  out, the trust's whole value.
- `Trust.Transfer.date`: the day of the transfer; left out, the trust's creation.
- `Trust.Transfer.amount`: what of the account is transferred, at its value that day; left out, everything it holds
  then.
- `GiftContribution.amount`: what was given to the trust for nothing in return.
- `GiftContribution.date`: the day it was given.
- `GiftContribution.contributorDetermines`: a fact of the deed (a sole trustee's power, a veto), never inferred.
- `LoanContribution.amount`: what was lent to the trust, not repaid in the plan.
- `LoanContribution.date`: the day it was lent.
- `LoanContribution.interestRate`: simple interest a year (0 to 1), from the day it is made.
- `LoanContribution.interestPaid`: whether each year's interest is paid by the trust on December 31; false, none is
  paid.
- `LoanContribution.mainReasons`: a fact of the lender's purposes; default true.
- `LoanContribution.interestAtArmsLength`: lent for value at that rate, with its interest paid, even below the
  prescribed rate.
- `Rollout.date`: the day the trust's shares are distributed to its capital beneficiaries.
- `Rollout.Distribution.share`: their share of each of the trust's holdings (above 0, up to 1); the shares add up to at
  most 1, the rest kept.
- `SharesAllocation.Share.beneficiaryId`: one of the trust's beneficiaries with an income interest, each given one
  share.
- `SharesAllocation.Share.share`: the beneficiary's share of the trust's income (0 to 1); the rest is kept.
