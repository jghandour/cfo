---
title: "Estate income tax"
order: 2
operations:
  - estate-income-tax
  - estate-income-tax-years
---

The estate income tax calculator (the `estate-income-tax` tool and `/api/v1/estate/income-tax`) works out a trust's T3
for a year: its income by line (capital gains, dividends at their actual amount, interest, other and foreign income with
the foreign tax withheld), its losses of other years and gifts, and what it paid or made payable to each beneficiary.
What it paid out comes off its income (line 29) and lands on each beneficiary's T3 slip, keeping its character (box 21
gains, 49 to 51 eligible dividends, 23, 32 and 39 other dividends, 25 and 34 foreign income and tax, 26 other income).
Each kind of dividend paid to a beneficiary is designated at the cent, rounded down (s. 104(19)): a fraction of a cent
left over is still their income, in box 26. *Designate to use its losses* keeps in the estate what its losses of other
years can absorb (s. 104(13.1), (13.2)). *Net capital losses claimed* (line 35), left blank, are claimed against the
gains the estate keeps; a larger claim, up to the year's taxable capital gains (one past them is taken to them, the
whole claim used up all the same), comes off the gains it can designate to the beneficiaries, the rest of theirs their
other income (box 26); what it claims past net income saves no tax and carries nothing forward (unless carrying charges
exceed property income, when s. 111(8) creates a non-capital loss), though the losses are used.

*Type of trust* is the T3's: a graduated rate estate (the estate that designated itself one, with its *Date of death*),
another testamentary trust, or an inter vivos trust such as a family trust. A graduated rate estate pays an individual's
graduated rates (and Ontario's surtax) while its year ends no more than 36 months after the death. *Tax year end* is the
T3's, December 31 if left blank: a graduated rate estate's year can end on another day, and its last one ends when its
36 months do, so the year they end in has two returns, that short one and the trust's from the next day to December 31.
Past them, and for any other trust, all of taxable income is taxed at the top rate,
{ref tax/personal/{year}/federal.json:brackets[4].rate as=percent} federally and
{ref tax/personal/{year}/on.json:splitIncomeRate as=percent} in Ontario with no surtax, and its gifts past the first
{ref tax/personal/{year}/federal.json:credits.donations.firstTier as=dollars} are credited at
{ref tax/personal/{year}/federal.json:brackets[4].rate as=percent} and
{ref tax/personal/{year}/on.json:credits.donations.trustAboveFirstTierRate as=percent}.

An *alter ego trust* (T3 code {source "T4013, Code number for the type of trust": 336}) or a *joint spousal or
common-law partner trust* ({source "T4013, Code number for the type of trust": 335}) is an inter vivos trust created
after {source "ITA s. 104(4)(a)(ii.1)": 1999} by a settlor {source "ITA s. 104(4)(a)(iv)": 65} or older (*Date trust was
created*, *Settlor's date of birth*), whose settlor, or the settlor and their spouse or common-law partner, alone
receive its income and use its capital while alive. It is taxed as any inter vivos trust on what it keeps. At the death
of the settlor, or the later of the two deaths (*Lifetime beneficiary's date of death*), its year ends that day, with
the deemed disposition of its property at fair market value (*Deemed disposition gains*, Form T1055); that year pays no
minimum tax, and what it paid out comes off its income only past the disposition's taxable gains, as the Income Tax Act
has it (s. 104(6)(b)): paid out or not, those gains are the trust's, and what it paid out within them is taxed in both
the trust and the beneficiary. Until then, what it pays anyone but the individual whose death that is (a beneficiary's
*Lifetime beneficiary*, ticked unless you untick it: a joint trust's first spouse to die) doesn't come off its income
either (s. 104(6)(b)), though the beneficiary is taxed on it too. The year after the death, to December 31, is any inter
vivos trust's.

*Date trust was created* is the T3's, for any trust: besides an alter ego or joint trust's conditions, the trust's
deemed disposition every {source "ITA s. 104(4)(b)": 21} years counts from it (an alter ego or joint trust's from its
lifetime beneficiary's death); left blank, none. *Holdings* (`holdings`) are its capital property other than depreciable
property, deemed disposed of at fair market value at the end of that day and reacquired (s. 104(4)). *Distributions*
(`distributions`) are its property given to beneficiaries in the year for their capital interests: at its cost amount,
no gain (s. 107(2)), unless s. 75(2) ever applied to property of the trust (`subsection75Applied`): each property then
goes at its fair market value (s. 107(4.1)) but the parts received from the beneficiary or their spouse, or from a
person no longer in existence (`receivedFrom`). *Carrying charges* (`carryingCharges`, line 15) are interest on money
borrowed to earn income from property and the other charges of Schedule 8: they come off before what's paid out, which
is at most the income left, and past the income they're the year's non-capital loss.

A holding of a corporation's shares can lose. A holding's *Winding-up* (`windingUp`) is its corporation's: what the
trust still holds of it is cancelled on the day of the distribution, its proceeds the paid-up capital returned (the rest
is a dividend, s. 84(2)), never a suspended loss; a distribution of some of the holding that day comes first, none
after. A loss on the shares, on a distribution at fair market value, the s. 104(4) day or a winding-up, first comes down
by the dividends on them (s. 112(3.2)): *Dividends on the shares* (`dividendsOnTheShares`), a part for each class and
history of the holding's shares, each with what the trust received on each share by the day. The capital dividends it
kept come off past the taxable dividends it kept or designated to people, and what it designated to a corporation,
partnership or trust comes off whole; a loss is reduced, never past nil (`stopLoss`). Shares the trust reacquired at a
s. 104(4) day count only dividends received after it, and the capital dividends come off only past half the lesser of
the loss and that day's gain on them (s. 112(3.3)): the day's, worked here for the year's own, or *Deemed disposition
gain per share* for an earlier year's. A disposition of some of a holding takes each part's share by its shares (a
convention). Left out, none received.

An allocation that is *deemed income of the person* (`deemedIncomeOfThePerson`) is what s. 75(2) makes a contributor's:
the trust reports it on a slip in their name (T4013), marked so, and takes it off its income whole. Its foreign income
(`foreignIncome`, before the tax) is theirs after the tax withheld on it (`foreignTaxPaid`, given only on such an
allocation), which they deduct (s. 20(11), (12)), and none of the trust's: box 25, nothing in box 34. `recipientId`, if
given, comes back on the allocation's slip, to tell the slips apart. A loss the section makes theirs is a negative
capital gain on an allocation of its own, in brackets in box 21 of a separate slip.

A trust other than a graduated rate estate pays the minimum tax where it's more:
{ref tax/personal/{year}/federal.json:minimumTax.taxRate as=percent} of taxable income with all of the regular gains it
keeps, {ref tax/personal/{year}/federal.json:minimumTax.giftedSecuritiesInclusionRate as=percent} of capital gains on
gifts of publicly listed securities (netted against any current-year regular net capital loss), no gross-up and half the
non-capital losses deducted added back, with no exemption, less
{ref tax/personal/{year}/federal.json:minimumTax.donationCreditAllowedShare as=percent} of the gift credit, with
Ontario's additional tax on it. *Minimum tax carryover* (`minimumTaxCarriedForward` by the last day of the taxation year
it arose in, such as `"2025-12-31"`, or `minimumTaxCarryover` as one prior-year amount) is what's left of the minimum
tax of the trust's last {ref tax/personal/{year}/federal.json:minimumTax.carryForwardYears} taxation years (Schedule 12
line 89; an estate's short year when its 36 months end counts as one, so two of them can end in one calendar year): it
comes off the federal tax down to that minimum amount, oldest year first up to what can be claimed, and Ontario's tax by
its share of what came off (the provincial trust tax form, line 23). Any balance older than
{ref tax/personal/{year}/federal.json:minimumTax.carryForwardYears} taxation years (on entry or left unapplied at year
end) expires into `carryoverExpired`; what remains plus this year's own additional tax goes to `carryoverByYear` (summed
in `carryoverForNextYear`). A graduated rate estate pays no minimum tax but works the same minimum amount, so it deducts
a carryover the same way, and, as the Income Tax Act has it (s. 120.2(3)), what its minimum amount is over its tax is
added to the carryover for the next year though it wasn't paid.

**Take care with *Minimum tax carryover for next year* on a graduated rate estate's return:** most of it can be minimum
tax the estate never paid. The Act lets it come off real tax for
{ref tax/personal/{year}/federal.json:minimumTax.carryForwardYears} years, mostly once the estate is past its 36 months
and taxed at the top rate, but CRA's forms say only a trust that paid minimum tax has a carryover, so expect CRA to deny
it on assessment before counting on it.

Gifts are claimed up to {source "ITA s. 118.1(1) \"total gifts\" (a)": 75%} of net income (capital gains on gifts of
publicly listed securities have a {source "ITA s. 38(a.1)": 0%} regular taxable capital gain and add no
{source "ITA s. 118.1(1)": 25%} B addition to that limit; enter the gift's eligible amount in `donations` as usual, and
any capital loss on gifted securities in `capitalGains`): *Gifts claimed* where it's given (the claim is the estate's,
taken to the limit where it's more), otherwise as many as leave the year's tax, federal and provincial, least, and no
more, in whole cents; the rest carries forward (up to five years). So a gift isn't used where the foreign tax credit,
which doesn't carry forward, would take the same tax, and is used against the province's tax left after the federal tax
is gone. Foreign tax up to {source "ITA s. 20(11)": 15%} of the foreign income is credited, federal first and the
province's on what's left, with any part the credits leave uncovered deducted under s. 20(12) unless that leaves higher
total tax; above {source "ITA s. 20(11)": 15%} it's deducted under s. 20(11). Each figure is worked exactly and shown to
the cent, so a total can be a cent from its parts.

*Instalment bases last year* and *the year before* (from the trust's last two T3s: the federal tax, line 47, and the
province's tax as its own Act takes it, line 48 where it deems nothing paid) give the year's instalments, as an
individual's: due on March 15, June 15, September 15 and December 15 when the year's tax and one of the two years
before's are over {ref tax/personal/payments.json:instalments.threshold as=dollars} (nothing is withheld from a trust,
so its tax, the bases' total, is what it owes), each day's amount by each method, worked on each tax's base on its own
and added (`currentYear`, a quarter of the year's tax; `priorYear`, a quarter of last year's; `noCalculation`, March and
June a quarter of the year before last's, September and December half of what last year's exceeds half of it by, so a
fall in one tax doesn't offset a rise in the other; `reminders`, what CRA's reminders ask, the no-calculation method on
the years' total tax). A graduated rate estate pays none; the year after its 36 months, and an alter ego or joint
trust's year after its lifetime beneficiary's death, has only the days after it begins.

Not covered: the facts the law asks of a T3 that the request can't express (other kinds of income and deductions, a
non-resident beneficiary, the minimum tax's other adjustments, a trust created before 1972).

## Fields

- `EstateIncomeTaxRequest.year`: The taxation year's tables the T3 is worked under; left out, the current year.
- `EstateIncomeTaxRequest.inflationRate`: The rate brackets for years after the latest reference data are indexed at.
  Left out, 0.
- `EstateIncomeTaxRequest.province`: The province whose tax the T3 is worked in; left out, the default province.
- `EstateIncomeTaxRequest.trustType`: The T3's type of trust (T4013's code number): a graduated rate estate, another
  testamentary trust, an inter vivos trust, an alter ego trust or a joint spousal or common-law partner trust. Left out,
  a graduated rate estate.
- `EstateIncomeTaxRequest.dateOfDeath`: The T3's date of death, a graduated rate estate's: it is one for no more than 36
  months after the death (s. 248(1) "graduated rate estate" (a)), so a year that ends past them is taxed as another
  trust's.
- `EstateIncomeTaxRequest.taxYearEnd`: The T3's tax year end, in the year: a graduated rate estate's ends where its
  accounts are made up to and at the latest when its 36 months do (s. 249(1)(b), (4.1)); any other trust's is December
  31. Left out, December 31.
- `EstateIncomeTaxRequest.trustCreated`: The T3's date the trust was created: an alter ego or joint trust's after 1999
  (s. 104(4)(a)(ii.1)). The 21-year days count from it (s. 104(4)(b), (c); an alter ego or joint trust's from its
  lifetime beneficiary's death). Left out, none.
- `EstateIncomeTaxRequest.settlorDateOfBirth`: An alter ego or joint trust's settlor's date of birth, for their age (65
  or older) when the trust was created (s. 104(4)(a)(iv)).
- `EstateIncomeTaxRequest.lifetimeBeneficiaryDateOfDeath`: The T3's "Did the lifetime beneficiary under the trust die in
  the year?", an alter ego or joint trust's: the settlor's death, a joint trust's the later of the two (s. 104(4)(a)).
  The year that includes it ends at the end of that day (s. 104(13.4)(a)). May also be after the year's end when
  refiling an earlier year for a loss carried back across the death so the short year is counted. Left out, they're
  alive.
- `EstateIncomeTaxRequest.capitalGains`: Schedule 1's capital gains realized, net; a net loss is negative, and its
  allowable part can go to the deceased's final return (s. 164(6)).
- `EstateIncomeTaxRequest.informationSlipsCapitalGains`: Schedule 1 line 1100, of `capitalGains`: the capital gains (a
  loss negative) on the T3 slips the trust itself received from its investments. Written back on the answer's
  `schedule1`; it moves no tax.
- `EstateIncomeTaxRequest.giftedSecuritiesCapitalGains`: capital gains realized on gifts of publicly listed securities
  to qualified donees (T3 Schedule 12 line 6, from Schedule 1A): {source "ITA s. 38(a.1)": 0%} regular taxable capital
  gain and no {source "ITA s. 118.1(1)": 25%} B addition to the {source "ITA s. 118.1(1) \"total gifts\" (a)": 75%} net
  income donation limit, with {ref tax/personal/{year}/federal.json:minimumTax.giftedSecuritiesInclusionRate as=percent}
  included in adjusted taxable income for minimum tax (s. 127.52(1)(d.1), netted against current-year regular capital
  losses under s. 3(b)). Capital losses on gifted securities remain in `capitalGains`.
- `EstateIncomeTaxRequest.deemedDispositionGains`: Form T1055's capital gains, net (a loss negative): the deemed
  disposition of the trust's capital property at fair market value (s. 104(4)), in the taxable capital gains with
  capitalGains.
- `EstateIncomeTaxRequest.netCapitalLosses`: Net capital losses of other years not yet applied, as assessed, one balance
  a loss year keyed by the last day of that taxation year (`"2025-12-31"`; a graduated rate estate's, the day its
  accounts are made up to) at its inclusion rate (T4037 ch. 5), applied oldest first at the year's rate (s. 111(1.1)(a),
  (3)(b)(ii)). Where two of the trust's taxation years end in one calendar year (the year an estate's 36 months end, s.
  249(4.1); a lifetime beneficiary's death, s. 104(13.4)(a)), the first's loss is named for the second by its own last
  day. A day no taxation year of the trust's ends on, loss years ending from 1988 to 2000, the year itself and years
  more than three taxation years after it are refused. An estate's accounts are made up to one day of the year (s.
  249(5)): where the loss years and carryover years given, here, in `nonCapitalLosses` and in
  `minimumTaxCarriedForward`, end its fiscal periods on more than one, each of the three naming one is refused.
- `EstateIncomeTaxRequest.nonCapitalLosses`: Non-capital losses of other years not yet applied, as assessed, one balance
  a loss year keyed by the last day of that taxation year, as `netCapitalLosses` is. Line 34 deducts those of the 20
  taxation years before the year, counted in the trust's own taxation years, and of the 3 after it, oldest first (s.
  111(1)(a), (3)(b)(i)). An older loss, or one of a taxation year ending before 2006, has expired: it isn't deducted and
  the result warns of it, as it does of what is left of a loss 20 taxation years old at the year's end. A day no
  taxation year of the trust's ends on, the year itself and years more than three taxation years after it are refused.
- `EstateIncomeTaxRequest.donations`: The estate's gifts of this year and the five before not yet deducted, gifts made
  by will among them (they are the estate's). Claimed up to the limit on net income; a graduated rate estate's may
  instead go to the deceased's final return or the year before.
- `EstateIncomeTaxRequest.donationsClaimedByTheDeceased`: Of `donations`, the graduated rate estate's gifts the
  deceased's final return and the year before deducted (the personal tax calculator's `estateGifts`, less what it
  carried forward). The estate's return can't claim them again, so it claims from what's left; at most `donations`.
- `EstateIncomeTaxRequest.nonCapitalLossDeduction`: T3 line 34, the non-capital losses of other years claimed this year
  (s. 111(1)(a)), at most the losses not expired; one past what net income less line 35 leaves takes taxable income to
  nil and is used up all the same. Left out, what that leaves.
- `EstateIncomeTaxRequest.amountsDesignated`: T3 line 28, the allocations designated taxed in the estate: its s.
  104(13.1) part (`income`) and its s. 104(13.2) part (`taxableCapitalGains`, shared by the gains designated under s.
  104(21), up to what s. 104(6) deducts; past the gains paid out, it comes off each one's other income at their share of
  the gains); each beneficiary's slip shrinks in proportion. Invalid where taxable income with it is above nil (s.
  104(13.3)): filed as nil, with a warning. Left out, as `policy.amountsDesignated` has it.
- `EstateIncomeTaxRequest.instalmentsPaid`: T3 line 51, what the trust paid by instalments toward this return, from its
  instalment statements; the answer's `step5` takes it off the total tax payable (line 50) for the balance owing or the
  refund (line 78). The answer's `instalments` are what was due, whatever was paid.
- `EstateIncomeTaxRequest.instalmentBasesLastYear`: last year's instalment bases, one for each tax, from the trust's
  last T3: the prior-year option pays a quarter of each on each instalment day; their total is last year's net tax
  owing.
- `EstateIncomeTaxRequest.instalmentBasesYearBefore`: the year before last's, which the no-calculation option reads with
  last year's, tax by tax.
- `EstateIncomeTaxRequest.incomeAllocations`: T3 line 29, of the allocations the estate deducts (s. 104(6)(b), "the
  amount that the trust claims"), at most line 27 less line 28 and at least what s. 75(2) makes a contributor's. What is
  neither claimed nor designated stays in the beneficiaries' income and is taxed in the estate too. Left out, as
  `policy.incomeAllocations` has it.
- `EstateIncomeTaxRequest.policy`: How each election left out is chosen (`T3Policy` below).
- `T3Policy.amountsDesignated`: How line 28 is chosen where `amountsDesignated` is left out: `NOT_ELECTED` (the default,
  no designation) or `MOST_THE_LOSSES_CAN_USE`, what of the gains and other income paid out the losses of other years
  can absorb while taxable income stays nil (nil where line 29 is given).
- `T3Policy.incomeAllocations`: How line 29 is chosen where `incomeAllocations` is left out: `IN_FULL` (the default),
  line 27 less line 28 as filed.
- `T3Policy.incomePayable`: How each payout's part that is income is chosen where `allocations[].slip` is left out:
  `UP_TO_THE_INCOME` (the default), one share of every kind leaving the trust's income paid out, at the cent with the
  remainder by largest remainder.
- `T3Policy.designations`: How each payout's designations (boxes 21, 23, 49 and 25) are chosen where
  `allocations[].slip` is left out: `IN_FULL` (the default), each kind designated in full.
- `T3Policy.netCapitalLossDeduction`: How line 35 is chosen where `netCapitalLossDeduction` is left out:
  `UP_TO_THE_GAINS_KEPT` (the default), against the taxable capital gains the trust keeps, within net income.
- `T3Policy.nonCapitalLossDeduction`: How line 34 is chosen where `nonCapitalLossDeduction` is left out:
  `MOST_THE_YEAR_CAN_USE` (the default), what net income less line 35 leaves, within the losses.
- `T3Policy.donationsClaimed`: How Schedule 11A line 11125 is chosen where `donationsClaimed` is left out: `LEAST_TAX`
  (the default), the whole-cent claim within the net income limit that leaves the year's tax least, and of those the
  least.
- `T3Policy.minimumTaxCarryoverClaimed`: How Schedule 12 line 98 is chosen where `minimumTaxCarryoverClaimed` is left
  out: `MOST_THE_YEAR_CAN_USE` (the default), the most s. 120.2(1)(b) allows, within the carryover.
- `T3Policy.foreignTaxDeduction`: How the s. 20(12) deduction is chosen where `foreignNonBusinessIncomeTaxDeducted` is
  left out: `CREDIT_FIRST` (the default), deducting what the federal and provincial foreign tax credits leave uncovered
  unless doing so leaves higher total tax; or `NOT_ELECTED`, none deducted.
- `T3Policy.foreignTaxCredit`: How Schedule 11 line 11180 is chosen where `foreignTaxCreditClaimed` is left out:
  `IN_FULL` (the default), the most s. 126(1)(b)'s limit allows.
- `EstateIncomeTaxRequest.Allocation.slip`: The beneficiary's T3 slip as the estate designates it, before line 28: box
  21 the gains designated (s. 104(21)), boxes 49 and 23 the dividends (s. 104(19)), box 25 the foreign income (s.
  104(22)), box 26 the rest of what is income, dividends not designated among it; what the payout has past the boxes is
  capital. Past the estate's income, each slip is taken at the share that pays it out; box 21 past the net taxable
  capital gains is taken to them, the taxable part past them in box 26; each with a warning. Left out, every payout is
  income up to the estate's income, each kind designated in full.
- `EstateIncomeTaxRequest.minimumTaxCarryover`: Schedule 12 line 89, the lump minimum tax carryover from prior years
  where origination years are not broken out (s. 120.2(1)); treated as arising in the preceding taxation year when
  `minimumTaxCarriedForward` is omitted, so refused in the trust's first taxation year, and mutually exclusive with
  `minimumTaxCarriedForward`.
- `EstateIncomeTaxRequest.minimumTaxCarriedForward`: Schedule 12 line 89, prior-year additional minimum taxes not yet
  deducted, keyed by the last day of the taxation year in which they arose (`"2025-12-31"`; s. 120.2(1)(a)): only
  amounts from the seven preceding taxation years, counted in the trust's own taxation years, apply, oldest first
  (FIFO), and older or unapplied seventh-year amounts expire unused into `carryoverExpired`. A day that isn't the last
  of an earlier taxation year of the trust's is refused, but the day twelve months before an estate's last as a
  graduated rate estate: the key the return of the year ending then carries a lump `minimumTaxCarryover` under where
  nothing names the day its accounts are made up to, taken as the year before that one. Mutually exclusive with a
  positive `minimumTaxCarryover`.
- `EstateIncomeTaxRequest.minimumTaxCarryoverClaimed`: Schedule 12 line 98, the minimum tax carryover claimed this year
  (s. 120.2(1)), at most the unexpired carryover of the seven preceding taxation years; past what the year's tax allows,
  taken to it. Left out, the most it allows.
- `EstateIncomeTaxRequest.foreignNonBusinessIncomeTaxDeducted`: The foreign tax on the income the estate keeps, past
  what s. 20(11) deducts, that it deducts from its income instead of crediting (s. 20(12)). Left out, as
  `policy.foreignTaxDeduction` has it.
- `EstateIncomeTaxRequest.foreignTaxCreditClaimed`: Schedule 11 line 11180, the federal foreign tax credit claimed (s.
  126(1)), at most the foreign tax left to credit; past the limit, taken to it. Left out, the most the limit allows.
- `EstateIncomeTaxRequest.Distribution.date`: The day the property is distributed, which a share of a holding needs: on
  or before the s. 104(4) day, it comes before that day's end.
- `EstateIncomeTaxRequest.DistributedProperty.share`: The share of the holding the property is, in place of a cost
  amount and value: its share of the holding's cost amount (after the s. 104(4) day, of its value at that day) and of
  its value at the distribution.
- `EstateIncomeTaxRequest.Holding.fairMarketValue`: The holding's fair market value at the end of the s. 104(4) day,
  where known.
- `EstateIncomeTaxRequest.Holding.yearEndValue`: The holding's value at the year's end, which a distribution on December
  31 reads as its value that day.
- `EstateIncomeTaxRequest.Holding.previousYearEndValue`: The holding's value at the end of the year before, which a
  distribution on another day reads as its value (a convention).
- `EstateIncomeTaxRequest.Holding.dividendsOnTheShares`: The holding's shares by class and history, each part with the
  dividends the trust received on each of its shares, by the day (s. 112(3.2), (3.3)); together the holding as the year
  finds it. Left out, none received.
- `EstateIncomeTaxRequest.Holding.windingUp`: Its shares cancelled on its corporation's winding-up, on the day of the
  distribution (s. 84(2)). Left out, not wound up in the year.
- `EstateIncomeTaxRequest.DividendsOnTheShares.shares`: The part's number of the holding's shares, as the year finds
  them: the parts' counts are their weights.
- `EstateIncomeTaxRequest.DividendsOnTheShares.deemedDispositionGainPerShare`: Shares the trust acquired at an earlier
  year's s. 104(4) day: its capital gain on each from that day's deemed disposition, nil where it gave a loss; s.
  112(3.3) then applies in place of (3.2). Left out, (3.2), until the year's own s. 104(4) day.
- `EstateIncomeTaxRequest.DividendsOnTheShares.capitalGainAtDeathPerShare`: A graduated rate estate's shares acquired as
  a consequence of the individual's death: the individual's capital gain on each from their disposition immediately
  before the death, nil where it was a loss (s. 112(3.2)(a)(iii)). In the estate's first three taxation years (counted
  as calendar years, the first ending December 31 of the year of death), half the lesser of the loss and that gain is
  left out of what comes off it; in a later year it changes nothing. A graduated rate estate's alone. Left out, none.
- `EstateIncomeTaxRequest.DividendsOnTheShares.received`: What the trust received on each share, by the day: since it
  acquired them, or since the end of the s. 104(4) day it acquired them at; days before the year may be given together.
- `EstateIncomeTaxRequest.Received.date`: The day the dividends were received, in the trust's taxation year or before:
  one on a distribution's day was received on the shares the trust still holds after it, one on a winding-up's day or
  the s. 104(4) day on the shares then disposed of.
- `EstateIncomeTaxRequest.Received.capitalDividendsPerShare`: Capital dividends the trust received, kept or designated
  under s. 104(20), s. 83(2) elected and not deemed taxable (s. 112(3.2)(a)(i)).
- `EstateIncomeTaxRequest.Received.taxableDividendsPerShare`: Taxable dividends the trust kept, or designated under s.
  104(19) to an individual (s. 112(3.2)(a)(ii)(A), (B)).
- `EstateIncomeTaxRequest.Received.designatedToCorporationsPartnershipsOrTrustsPerShare`: Taxable dividends designated
  under s. 104(19) to a corporation, partnership or trust (s. 112(3.2)(b)(i)).
- `EstateIncomeTaxRequest.Received.lifeInsuranceCapitalDividendsDesignatedPerShare`: Life insurance capital dividends
  designated under s. 104(20) to a corporation, partnership or trust (s. 112(3.2)(b)(ii)); s. 112(3.3) has none.
- `EstateIncomeTaxRequest.Received.ownedSince`: The day the trust acquired the shares the dividends were received on
  (the latest, acquired on several; shares acquired because of s. 104(4), the day after that day). A qualified dividend
  is left out, or one designated to a corporation, partnership or trust counted with those kept, only on shares owned
  throughout the 365 days before the disposition (s. 112(3.31)(b), (3.32)(b), (3.2)(a)(ii)(C)(I)); a s. 104(4) day's, at
  the end of that day, takes the 365 days ending with it. A disposition after the year's own s. 104(4) day takes its
  shares as acquired the day after it. Left out, not established.
- `EstateIncomeTaxRequest.Received.fivePercentOrLessOfEachClassOwned`: Whether, when they were received, the trust and
  those the case names owned {source "Income Tax Act s. 112(3.31)(a)": 5%} or less of each class of the payer: for those
  designated, the trust, the beneficiary and those not at arm's length with the beneficiary; for those kept, the trust
  and those not at arm's length with it (s. 112(3.31)(a), (3.32)(a)). Dividends whose tests differ are given as receipts
  of their own on the day. Left out, not established.
- `EstateIncomeTaxRequest.Received.lessThanFivePercentOfEachClassOwned`: For the taxable dividends designated to a
  corporation, partnership or trust: whether the trust, the beneficiary and those not at arm's length with it owned less
  than {source "Income Tax Act s. 112(3.2)(a)(ii)(C)": 5%} of each class of the payer, so they count with those kept (s.
  112(3.2)(a)(ii)(C)); established, {source "Income Tax Act s. 112(3.32)(a)": 5%} or less is too, so they are also left
  out of the dividends designated (s. 112(3.32)(a) names the same persons). Left out, not established.
- `EstateIncomeTaxRequest.Received.receivedByAnIndividual`: For the taxable dividends designated to a corporation,
  partnership or trust: the trust establishes an individual (other than a trust) received them in the end, so s.
  112(3.32) leaves them out.
- `EstateIncomeTaxRequest.Received.receivedUnderSubsection84_3`: Whether they were received on a redemption, acquisition
  or cancellation of the shares (s. 84(3)): taxable dividends so received and designated to a corporation, partnership
  or trust are qualified dividends, which the tests of the shares owned can leave out, only as the fields below or
  `receivedByAnIndividual` say (s. 112(6.1)(b)(iii)).
- `EstateIncomeTaxRequest.Received.designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation`: The s. 84(3)
  taxable dividends designated to a beneficiary that was a private corporation when it received them, paid by another
  private corporation: qualified (s. 112(6.1)(b)(iii)(B)(II)).
- `EstateIncomeTaxRequest.Received.designatedToATrustThatDoesNotDesignateIt`: The s. 84(3) taxable dividends designated
  to another trust that doesn't designate them in its turn: qualified (s. 112(6.1)(b)(iii)(B)(III)).
- `EstateIncomeTaxRequest.Received.designatedToAPartnershipWhoseMembersQualify`: The s. 84(3) taxable dividends
  designated to a partnership all of whose members were individuals, private corporations of another private payer or
  trusts that don't designate them: qualified (s. 112(6.1)(b)(iii)(B)(IV)).
- `EstateIncomeTaxRequest.WindingUp.date`: The day of the winding-up's distribution, the shares cancelled with it (a
  convention).
- `EstateIncomeTaxRequest.WindingUp.proceedsOfDisposition`: The paid-up capital returned on the shares, their proceeds
  of disposition (s. 54 "proceeds of disposition" (j)).
- `EstateIncomeTaxRequest.WindingUp.contributions`: Each contributor's part of the holding at the winding-up, s. 75(2)'s
  property: that part of the gain is theirs.
- `EstateIncomeTaxRequest.ReceivedFrom.share`: The part of the distributed property received from the person, or bought
  with what they gave (s. 107(4.1)(c)(i): "property for which the property was substituted"). Left out, all of it.
- `EstateIncomeTaxRequest.ReceivedFrom.inExistence`: Whether the person exists at the distribution (s. 107(4.1)(d)).
  Left out, true.
- `EstateIncomeTaxRequest.Allocation.recipientId`: The slip's recipient as the caller identifies them (a person, a trust
  or a corporation), given back on the slip. Left out, none.
- `EstateIncomeTaxRequest.Allocation.beneficiaryCode`: The slip's box 18, the type of beneficiary: `INDIVIDUAL`,
  `CORPORATION` or `TRUST`. A corporation's slip leaves the dividends' taxable amounts and credits (boxes 32, 39, 50 and
  51) blank, which T4013 fills only for an individual or a trust. Left out, `INDIVIDUAL`.
- `EstateIncomeTaxRequest.Allocation.dividendsDesignated`: Whether the return designates the dividends paid to the
  beneficiary (s. 104(19)). False for one with no taxation year in which the trust's ends (a corporation that ceases to
  exist before it): they're paid but not designated, on the slip's box 26, deducted by the trust, whose own they stay
  for their gross-up and credit. Not with a slip given, nor on s. 75(2)'s allocation. Left out, true.
- `EstateIncomeTaxRequest.Allocation.capitalGains`: The net capital gains allocated, the whole amount; a loss (negative)
  is only s. 75(2)'s, the contributor's allowable capital loss, on a slip of its own.
- `EstateIncomeTaxRequest.Allocation.otherIncome`: The other income allocated to the beneficiary, which keeps its
  character on their slip.
- `EstateIncomeTaxRequest.Allocation.foreignIncome`: The foreign income allocated, before the foreign tax withheld,
  which is designated with it in proportion (s. 104(22)). s. 75(2)'s is the contributor's income from the property.
- `EstateIncomeTaxRequest.Allocation.foreignTaxPaid`: s. 75(2)'s alone: the foreign tax withheld on its foreignIncome,
  which comes off it on the contributor's slip (s. 20(11), (12)); the trust's own goes with its income in proportion.
- `EstateIncomeTaxRequest.Allocation.individualWhoseDeathIsThatDeath`: An alter ego or joint trust's: whether the
  beneficiary is the individual whose death is that death or later death (s. 104(6)(b) B(i)(A)). Left out, true.
- `EstateIncomeTaxRequest.Allocation.incomeOfTheTrust`: The beneficiary's share of the trust's income for the year as
  its own accounts and terms have it, not the Act's ("computed without reference to this Act", s. 104(13.1)), from the
  trust's accounts: what a s. 104(13.1) designation is shared by. Give it where the terms make it something other than
  what the trust paid them of its income (a gain that is capital under the terms is none of it). Left out, what it paid
  them, a gain whole and a dividend as received. Not given on an allocation that is `deemedIncomeOfThePerson`.
- `EstateIncomeTaxRequest.Allocation.deemedIncomeOfThePerson`: Whether s. 75(2) deems the allocation income of the
  person, a contributor's: reported on their slip, not the trust's income. Left out, false.
