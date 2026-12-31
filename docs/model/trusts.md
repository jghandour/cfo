# Trusts in the plan

## Scope

- Models discretionary inter vivos (family) trusts (`INTER_VIVOS_TRUST`), alter ego trusts (`ALTER_EGO_TRUST`), and
  joint spousal or common-law partner trusts (`JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST`) holding corporate shares,
  cash, and investments, filing an annual T3 through the estate income tax calculator (docs/model/estate-tax.md) and
  attributing income and gains through the spousal attribution calculator (docs/model/spousal-attribution.md).
- Out of scope (refused or not expressible): docs/model/README.md, Scope (pre-1972 trusts, fixed-share family trusts,
  non-resident trusts or beneficiaries, a corporation outside the plan or on an alter ego or joint trust as a
  beneficiary, a rollout to a corporation, preferred beneficiary elections, trust-to-trust transfers, unpaid loan
  interest accrual, beneficiary death within 30 days after a rollout, and a change of trustees or a rollout acquiring
  control of a corporation whose year doesn't end December 31).
- A trust takes account `transfers` in place of `holdings` (not both); `holdings` without an account are the trust's
  from creation, and freeze subscriptions are its own from the freeze. A suspended loss from a rollout (s. 40(3.4)(a))
  is released under s. 40(3.4)(b)(i) only when the distributed shares pass at a death.

## Distributions and payouts

- **Shareholder dividends**: a trust holds corporate shares like any other shareholder (`TrustId`); class dividends paid
  to it count among the corporation's dividends `toPeople` (s. 104(2)), and unpaid amounts warn `DIVIDENDS_NOT_PAID`.
- **Payout allocation**: each dividend is distributed on the day received (paid in the year, s. 104(24)) according to
  `allocation`: `EQUAL` (default: split equally among living beneficiaries with an `income` interest, excluding
  dependants), `SHARES` (named shares per beneficiary, remainder kept by the trust), or `KEEP` (all retained). Capital
  dividends are non-taxable (s. 83(2)) and not paid out; a drawn capital dividend later retyped as taxable
  (docs/model/corporations.md) remains retained and taxed in the trust (though any s. 75(2) gift portion is still
  attributed to the contributor).
- **Beneficiary taxation and designations**: a taxpayer's payout enters the household cash-flow account and is
  designated under s. 104(19) on the trust's T3 so it retains its dividend character (T3 boxes 49/23; T1 lines
  12000/12010). Payouts are rounded down to the cent so distributions never exceed trust income (s. 104(6)(b)). A
  dependant's allocation still leaves the plan with a warning (`TRUST_DEPENDANT_ALLOCATION`) rather than being routed
  into their single-person return, while the trust deducts it under s. 104(6), and is rolled up in
  `HouseholdYear.dependants` (`DependantYear.trustDistributions`) and `PlanTotals.dependants`
  (`DependantTotals.trustDistributions`).
- **A corporation as a beneficiary** (a family trust's, one of the plan's corporations, named by `beneficiaryId`): paid
  by the allocation as a person is on the days it exists (`TrustPayouts.payable`: not closed before the day; on its
  closing day, before its winding-up's distribution), never of its own dividends nor those of a corporation holding its
  shares (Decisions, 3). Under `EQUAL` it shares as an income beneficiary (it's no dependant), the interest kept back
  for a loan to the trust comes out first, and s. 75(2)'s part of a payout is the contributor's income and the
  corporation's cash. The part of its payouts that is the trust's income is designated to it under s. 104(19) (its T3
  slip's beneficiary code CORPORATION, without the gross-up and credit boxes, docs/model/estate-tax.md): a taxable
  dividend it received on the payer's shares, from the payer, on its Schedule 3 (docs/model/corporate-tax.md), booked in
  its cash on the payout's day (docs/model/corporations.md). Its payouts are no one's split income (a corporation is no
  specified individual, s. 120.4(1)), so an `interestValue` on it (a person's interest for TOSI's related business test)
  is refused. The closing year as written (Decisions, 6): a corporation that ceases to exist before December 31 has no
  taxation year in which the trust's ends, so s. 104(19) designates none of what the trust paid it that year and s.
  104(13)(a) includes it in no one's income; the trust still deducts it (s. 104(6)(b)), allocating it as dividends paid
  but not designated (box 26) and keeping their gross-up and credit, and the corporation takes it as cash alone, with no
  Schedule 3 row. One closing on December 31 has a year in which the trust's ends, and is paid as any other. A
  corporation whose taxation year ends on another day than December 31: the trust's year is the calendar year (s.
  249(1)(c)), its payouts decided on all the calendar year's receipts by date, a payer's from each of its taxation years
  the calendar year touches (a June 30 payer's January to June and its next year's July to December), and the
  beneficiary takes each payout in its taxation year holding the day. The part that is the trust's income is the
  beneficiary's for its taxation year in which the trust's year ends (s. 104(13)(a): "the trust's taxation year that
  ended in the particular year"; s. 104(19): "in the taxpayer's taxation year in which the particular taxation year
  ends"), which is the year holding the day only where that year also holds the trust's December 31 (a June 30
  corporation's July to December); if a payout arrives in a taxation year ending before it (its January to June), that
  earlier year books only the cash (`FromTrust.cashOnly`) and the next taxation year holding the trust's December 31
  includes the designated income on December 31 with zero cash (`FromTrust.incomeOnTrustYearEnd`). Where the calendar
  year's later receipts move what an already-closed taxation year took, `TrustPayoutsByDate` records the settled
  receipts and delta in `LastRunPools` so `PaymentRounds` converges across runs (instead of stopping). And where the
  payer and the beneficiary's years end on different days: the designated dividend's Part IV reads the payer's year in
  which it paid (s. 186(1)(b)), as a holder's does (docs/model/corporations.md). Validation refuses, on the
  corporation's `taxYearEnd`, a trust's rollout of shares of a corporation whose year ends on another day, held by the
  trust directly or through a corporation of the plan (`YearEndNoRollout`), and a change in the beneficiaries of a trust
  holding such a corporation's shares (directly, by a freeze's new shares, or through a corporation of the plan) before
  the plan's last year: a taxpayer beneficiary dying, a dependant's life expectancy ending or born after the start, a
  corporate beneficiary that may cease (`YearEndTrustBeneficiariesKept`), each as a possible acquisition of control
  ending the corporation's year (s. 249(4)(a), 256(7)(h)). A freeze of such a corporation is refused as well
  (`YearEndNoFreeze`).
- **Funding dividends through trusts**: when a trust holds shares of a class drawn on for household funding or top-ups,
  its payouts to household taxpayers are booked on the day received as part of meeting the shortfall
  (docs/model/corporations.md). Any loan interest owed by the trust is held back from same-day taxable receipts before
  calculating payouts.
- **TOSI through a trust** (docs/model/tosi.md): designated dividends paid to a taxpayer are deemed received on the
  trust's shares (s. 104(19)) and tested by the TOSI calculator with no direct share ownership (so excluded-shares
  exclusions do not apply, though excluded-business and 65+ spouse exclusions can); split income warns `TOSI`. For
  related-business tests (s. 120.4(1)(c)(i)(B)), each beneficiary's interest counts at the trust's holding value times
  `interestValue` (default: 100%). The trust itself pays no TOSI.
- **T3 filing, instalments, and reporting**: each year from creation, the trust files a T3 (retained income taxed at top
  rates, s. 122(1)(a); Taxation Act, 2007 s. 7.1(1)), with tax paid from cash/investments 90 days after year end (s.
  248(1), adjusted for holidays). Instalments (s. 156(1), docs/model/estate-tax.md) follow `instalments` (`AUTO`,
  `QUARTERLY`, or `NONE`) using `opening.instalmentBases` and `opening.instalmentBasesYearBefore` for pre-plan years
  (each later year's T3's own, `instalmentBases()`: a base for each tax, docs/model/estate-tax.md;
  `opening.balanceOwing` settles on the first year's balance-due day); `AUTO` pays only when both prior-year and
  current-year tax exceed the $3,000 threshold. Prior-year minimum tax carryover enters by origination year from
  `opening.minimumTaxCarryover` (each a taxation year of the trust's before the plan's first: a year before the one it
  was created in, when it had no taxation year, is refused, `OpeningTrustMinimumTaxYears`; balances older than 7 years
  before the start expire at start with `MINIMUM_TAX_EXPIRED`), carries across years in `carryoverByYear` (consumed
  oldest first), and warns `MINIMUM_TAX_EXPIRED` when any 7-year balance expires unrecovered at year end. Each
  trust-year is reported in `trusts`, keyed by the trust's id: its T3 as the estate income tax calculator answers it
  (`tax`, with `schedule1`'s lines 1100 and 21 and `step5`'s lines 50, 51 and 78: the year's instalments as paid and the
  balance owing or refund) beside the planner's own figures (its cash, its investments, and `taxPaid`, the cash the year
  paid of the T3 before's line 78, less what a loss carried back refunded), and `trustTax` is included in total tax; the
  `calculator-requests` endpoint supports `TRUST` (`trustId`) for its first-year T3 request.

## Contributions, loans and attribution

- **Reversionary trusts (s. 75(2))**: a `GIFT` contribution (or an account transfer) where the contributor has a
  `capital` interest (default true) or `contributorDetermines` attributes that property's share of trust dividends,
  investment income, and capital gains/losses (including deemed dispositions and rollouts at FMV) to the contributor
  while alive and resident in Canada (docs/model/spousal-attribution.md). Under s. 74.5(13), TOSI applies first to a
  beneficiary's split-income payout (unless payouts exceed trust income, Readings); attributed amounts are reported on a
  T3 slip in the contributor's name (`deemedIncomeOfThePerson`) so they are not taxed in the trust.
- **Spousal and minor attribution (s. 74.3(1))**: for a `GIFT` not caught by s. 75(2) (or a non-qualifying `LOAN`), the
  spousal attribution calculator attributes a spouse's or minor dependant's non-split-income payouts (s. 74.3(1)(a)) and
  a spouse's designated capital gains (s. 74.3(1)(b)) to the transferor across all property transferred by that
  individual to the trust (shares and account holdings combined), on a T3 slip in the transferor's name.
- **Loans to a trust (`LOAN`)**: a genuine loan is not a s. 75(2) contribution (Readings). Interest (`interestRate`) is
  paid December 31 into the lender's cash-flow account (T1 line 12100; T3 line 15). A loan at or above the prescribed
  rate (`PrescribedRates`) or an arm's-length rate (`interestAtArmsLength`) with `interestPaid` true is exempt from ss.
  74.3 and 56(4.1) (ss. 74.5(2), 56(4.2)); otherwise s. 74.3 applies (net of interest) and, when `mainReasons` is true
  (default), s. 56(4.1) attributes non-split-income payouts to non-arm's-length beneficiaries outside s. 74.1.
- **Corporate attribution (s. 74.4)**: a trust holding corporate shares (directly or via a freeze) makes its
  beneficiaries specified shareholders (s. 248(1)(e), docs/model/corporate-attribution.md) unless
  `designatedPersonsExcluded` is set (s. 74.4(4)), which bars designated persons from receiving income or capital while
  they are designated persons. Split-income payouts to a designated person reduce deemed interest under s. 74.4(2)(g).
- **Spouse-funded account transfers**: if an account transferred to a trust was partly funded by the owner's spouse, the
  spouse is treated as an indirect transferor under s. 74.3(1) (s. 74.5(9)) for their funded share of the owner's
  payouts, remaining minor payouts not taken by the owner's attribution, and s. 75(2) gains/losses (s. 74.2(1)), unless
  that funding came from a qualifying direct spousal prescribed-rate loan (`spousalLoans`, s. 74.5(2)) whose rate and
  timely-interest conditions continue to be met.
- **Payouts exceeding trust income**: when payouts exceed trust income (e.g., due to loan interest), non-s. 75(2)
  payouts are scaled pro rata to each T3 slip's income share (`incomePayable`), with the excess booked as non-taxable
  capital.

## Investments and accounts

- **Funding from accounts (`transfers`)**: a trust may be funded on or after creation by transferring all or part of a
  non-registered account (`fromAccountId`) after same-day payments, averaging ACB first (s. 47(1)). Each co-owner's
  `ownerShare` is their own transfer: an alter ego or joint partner trust's settlor transfers at cost (s. 73(1.01)(c),
  no gain); any other transfer (to a family trust, or a co-owner's share to the settlor's lifetime-benefit trust) is a
  gift at fair market value (s. 69(1)(b), (c)). Multiple transfers dilute earlier transfers' shares of the trust's
  investments by value on each transfer date; reinvested trust income dilutes transfer shares as the trust's own
  property.
- **Portfolio management and payouts**: retained cash is invested in `holdings` (or transferred holdings) and drawn to
  pay T3 tax and loan interest; distributions are reinvested between flow dates (`DistributionHandling.REINVEST`:
  `Trust` has no `PAY_OUT` or `TO_CASH` option of its own). `Trust.holdings` supports in-account cash
  (`SummaryHoldings.cashBalance` / `cashReturnRate` and listed `Investment.Type.CASH` holdings), and `transfers` from a
  `NonRegisteredAccount` carry over any in-account cash (including cash accumulated under
  `DistributionHandling.TO_CASH`); in-account cash earns interest at its rate, keeps ACB equal to value with no capital
  gain or loss (excluded from `PropertyTrades` and s. 104(4) stop-loss tracking), and is drawn first under
  `SummaryCashRule` or `GainOrderRule` while deposits buy non-cash holdings when any exist. On December 31, investment
  income (interest, dividends, and distributed/realized gains; foreign income is kept unless attributed under s. 75(2))
  is paid out by `allocation` (boxes 26, 49, 23, 21), a corporate beneficiary's into its cash-flow account
  (`CorporateFlow.FromTrustInvestments`): box 26 its investment income (s. 108(5)(a)), boxes 49 and 23 a Schedule 3 row
  from the listed payers it isn't connected with (s. 104(19), 112(1), 186(1)(a)), box 21 its capital gain and CDA (s.
  104(21), 89(1) "capital dividend account" (a)(i.1)); the part no income of the trust's, or s. 75(2)'s, cash with no
  income. Its part of the year's dividends is designated to it, so s. 112(3.2)(b) takes it off the trust's loss on the
  shares (docs/model/capital-property.md, In the projection), each type apart. On a s. 104(4) day the T3 takes the
  portfolio a property each (its cost amount and value at the day's end, and as one part the dividends received on it, a
  receipt for each day its shares were acquired with the facts s. 112(3.31), (3.32) and (3.2)(a)(ii)(C) ask, which the
  T3 applies: `PropertyTrades.trustDeemed`), so a loss on one share is reduced and not netted with another's gain first;
  the property's shares taken together, as a sale's are (a convention). The shares reacquired the next day carry the
  day's gain on the property (nil where a loss), so a later loss on them, a sale's or the next s. 104(4) day's, takes
  (3.3) with it, counting only what's received after the day. Because trust T3s run after the household, the plan
  iterates up to 8 rounds until trust payouts and s. 74.3 figures settle (warning `TRUST_PAYOUTS_UNSETTLED` if
  unsettled).
- **Superficial and suspended losses** (docs/model/capital-property.md): the trust's investment trades participate in
  household and corporate superficial-loss testing (ss. 54, 40(2)(g)(i), 53(1)(f)), and the trust's own losses are
  suspended under ss. 40(3.3) and (3.4) when the trust or an affiliated person (majority-interest beneficiaries and
  their spouses, a corporate beneficiary and those affiliated with it, s. 251.1(1)(g)) acquires identical property
  within 30 days. A lender at a reasonable rate is no contributor (s. 251.1(3)) only while dealing at arm's length with
  the trust: related to none of its beneficiaries and dealing at arm's length with each corporate one (s. 251(1)(b)). A
  s. 104(4) deemed disposition is ordered after same-day sales and is neither a superficial loss nor a suspended one: s.
  54 "superficial loss" (c) sets it aside, and s. 40(3.3)(a) takes no disposition (c) to (g) describe.

## Rollouts and deemed dispositions

- **21-year rule (s. 104(4)(b))**: every 21 years after creation (or after the lifetime beneficiary's death for an alter
  ego or joint partner trust), the trust is deemed to dispose of and reacquire its shares and investments at fair market
  value (valued as at a freeze or death), triggering a capital gain on the T3 (warned `TRUST_21_YEAR_DISPOSITION`,
  except any s. 75(2) contributor share).
- **Alter ego and joint partner trusts**: require `settlorId` (a taxpayer 65 or older at creation, created after 1999),
  `EQUAL` allocation, and income interests restricted to the settlor (and spouse for a joint trust) (s. 248(1), s.
  104(4)(a)). Shares transfer in at cost on creation (s. 73(1.01)). At the end of the lifetime beneficiary's death day
  (later of the two for a joint trust), the trust has a deemed disposition (Form T1055) and a year end (s.
  104(13.4)(a)); payouts to the first-dying spouse of a joint trust are not deductible under s. 104(6)(b) B(i)(A). The
  trust's property is outside the deceased's estate and probate (Readings).
- **Last death and association**: at the plan's last death, trust shares, cash, and investments (net of unpaid T3 tax)
  are included in `familyShares` and `toHeirs` untaxed (docs/model/shares-at-death.md). For association (s. 256(1.2)(f),
  docs/model/association.md), every living beneficiary of a discretionary family trust is deemed to own all its shares
  (along with any s. 75(2) contributor); alter ego and joint trust beneficiaries are deemed to own their `interestValue`
  share.
- **A loss on the trust's shares (s. 112(3.2), (3.3))**: each year the T3 disposes of a holding (a rollout at fair
  market value, a s. 104(4) day, a winding-up), it's given the dividends the trust received on the shares per share by
  the day (`dividendsOnTheShares`): the capital dividends it kept and the taxable dividends it kept or paid to people,
  those before the plan's first year (and a s. 104(4) day's gain before it) from its `opening.dividendsOnTheShares`, on
  each share it held at the start (the gain only on shares held at that day's end: a freeze's new shares subscribed for
  after it weren't acquired because of s. 104(4), so (3.2) applies to them, not (3.3)), a part for each history of
  shares (those held from its creation, a freeze's new shares from the freeze, and after a s. 104(4) day every share
  then held, counting what's received after it, with the day's whole gain on the holding per share, a s. 75(2)
  contributor's part among it: (3.3)(a)(iii)(B)'s "the trust's capital gain from the disposition").
- **Winding-up of a corporation the trust holds (s. 84(2))**: the shares are cancelled on its closing day, a disposition
  on the T3 (`windingUp`) for the paid-up capital returned to the trust (s. 54 "proceeds of disposition" (j)), which is
  its cash; a loss, reduced as above, is never suspended (s. 40(3.3)(c)); the part of the gain or loss s. 75(2) makes a
  contributor's is on their return as at a rollout. The s. 84(2) dividends are received and paid out as any dividend.
- **Rollouts (`rollout`, s. 107(2))**: on its date, a trust distributes specified shares of its corporate holdings to
  capital beneficiaries at cost amount (s. 107(2), no gain) unless s. 107(4.1) (s. 75(2) ever applied to any trust
  property: each corporation's shares then go at fair market value but the part bought with what the recipient or their
  spouse contributed, or a contributor since dead did, each plan contributor's part what they gave of all the
  contributions that bought the shares, `ContributedProperty.receivedFrom`) or s. 107(4) (lifetime-benefit trust
  distribution to a non-lifetime beneficiary before death) forces fair market value (s. 107(2.1), warning
  `TRUST_ROLLOUT_AT_FAIR_MARKET_VALUE`). Rollouts before the 21-year day remove distributed shares from that deemed
  disposition; rollouts to barred designated persons under `designatedPersonsExcluded` are refused.
  - A loss on an FMV rollout to an affiliated beneficiary is suspended (s. 40(3.4)(a)) and released (s. 40(3.4)(b)(i))
    when the shares pass at a death to a non-affiliated heir or estate (with any s. 75(2) share attributed to the
    contributor if alive and resident).
  - From the rollout date, beneficiaries hold the distributed shares directly (at rolled-over cost or FMV) for all
    subsequent dividends, association periods, TOSI excluded-shares tests, corporate attribution, deaths, s. 112(3.01)
    stop-loss tests, and estate freezes (including distributing a trust's freeze new shares; post-freeze shares rolled
    out to a freezor remain unfrozen growth shares).

## Decisions: a corporation as a beneficiary

The owner's, each built as recommended; the numbers are those the code's comments on a corporate beneficiary cite ("the
owner's decision 3").

1. **Named by one `beneficiaryId`** on a beneficiary and on a `SHARES` share: a person or a corporation of the plan,
   resolved against the plan as a shareholder's `holderId` is (docs/api.md: "A field that may name more than one kind
   ... is resolved against the plan"). The old `personId` is refused as an unknown field. The alternatives were a
   `corporationId` beside `personId` (two fields, one of them required) or `personId` kept as an alias: both against
   docs/api.md (one field resolved where it may name more than one kind; unknown fields rejected).
2. **A funding draw is paid by the allocation like any receipt**, the corporation's part booked in step with the
   household (`LockstepFunding.drawnBefore`, docs/architecture.md, The CDA in step), so its own capital dividend quotes
   are made on the cash it has received; where the draw's days can't be known before the year ends, its year runs at the
   year's end, as a corporate co-holder's does. The alternatives were the trust keeping the corporation's part of a
   draw, or booking it at the year's end only (its quotes in the year made short of that cash).
3. **No part of a dividend from itself or from a corporation holding its shares**, directly or through other
   corporations, on any day of the plan (`DividendsThroughTrusts.mayReceive`: the shares entered and a freeze's
   subscribers): under `EQUAL` the others share its part, under `SHARES` its share is kept. Corporations receiving each
   other's dividends in a circle through trusts are refused ("corporations can't receive each other's dividends in a
   circle through trusts", `TrustPaymentsNotCircular`), over the union of every day's holdings and beneficiaries. Why: a
   dividend coming back to its payer through the trust would make the payer's year depend on itself; with the receipt
   graph acyclic, the corporations run payers first (`OwnershipGraph.payersFirst()`, worked once) and the rounds agree
   one round past the payers'. "On any day", not on the dividend's day: the same rule makes the payouts and the order's
   edges, and an order good on one day and not another can't be; so a corporation that holds the payer only later takes
   none of its dividends before then either. The alternatives were paying it and leaving the circle to the rounds (with
   no assurance they settle), and the bar on the dividend's day alone.
4. **The trust's year-end investment income is paid to a corporation too**, by the allocation, as a fund's T3 slip to
   its own accounts is (Investments and accounts, above): s. 104(13)(a), (19) and (21) reach any beneficiary, so the
   income goes where the allocation sends it, as a person's part does. The alternative was keeping a corporation's part
   in the trust, taxed there at the top rate, until the year-end income was built for it.
5. **What's left out** is docs/model/README.md's Scope: a corporation outside the plan, on an alter ego or joint trust,
   or receiving a rollout, and a plan trust as another's beneficiary, each refused on its field.
6. **A corporation closing before December 31 is paid as the law reads** (above): payable while it exists, its payouts
   that year undesignated cash. The alternative, paying it nothing that year (the others sharing its part), is a
   planner's convention the law doesn't ask for: the trust may pay it while it exists, and its deduction (s. 104(6)(b))
   reaches what became payable to any beneficiary. The oddity, cash that is no one's income, is the law's.
7. **No deed term bars corporations a designated person owns**: `designatedPersonsExcluded` bars persons alone. Barring
   such a corporation would save nothing in law, since s. 74.4(4)(a) fails for its shareholders whatever the trust pays
   it (their interest in the trust's corporation is through the corporate beneficiary, not "a beneficial interest in
   shares ... held by a trust", docs/model/corporate-attribution.md), and would only cost it its payouts. The
   alternative was a deed term (a field) barring them.

Two conventions go with them: a payout's day is the trust's receipt's (the plan pays out the day it receives), the day
s. 186(4)'s connection is taken on (docs/model/corporate-tax.md, Conventions); and a payer's dividends of a day are
shared over all the trust's shares of it (Conventions, Dividends on the shares, per share).

## Readings

- **Payouts past trust income**: s. 74.5(13) carves out of s. 75(2) only amounts included in split income (via s.
  104(13)(a)). Because s. 75(2) payouts stand outside the T3's pro-rata scaling (docs/model/estate-tax.md), when total
  payouts exceed trust income, no portion of a s. 75(2) payout is included in split income and the entire payout from
  the property attributes to the contributor (an all-or-nothing cliff at income = payouts).
- **Affiliation for s. 40(3.3)(b)**: under s. 251.1(1)(g), a trust is affiliated with its majority-interest
  beneficiaries and their spouses. All beneficiaries of a discretionary family trust qualify (s. 251.1(4)(d)(i)); for
  alter ego and joint trusts, living income beneficiaries qualify (s. 251.1(3)(a)), and after their death a capital
  beneficiary qualifies if their and their spouse's combined `interestValue` exceeds 50% (s. 251.1(3)(b)).
- **Portfolio income**: income from a trust's investment portfolio (listed securities, bonds, deposits) is property
  income rather than private-share dividends or related-business income, so it is not split income under s. 120.4(1) and
  is not attributed under ss. 74.3, 75(2), or 56(4.1) unless the holdings themselves were transferred from an account.
- **Multiple transferors under s. 74.3**: where co-owners both transfer to a trust for a common designated person, each
  transferor's s. 74.3(1)(a) lesser is applied in transfer order against remaining unattributed payouts.
- **Spouse-funded account moved to a trust**: moving spouse-funded property into a trust is an indirect transfer by the
  funding spouse under s. 74.3(1) (s. 74.5(9)), attributing the spouse's share of s. 12(1)(m) payouts and designated
  gains (s. 74.3(1)(b)), except where s. 74.5(2) exempts property acquired with a qualifying direct spousal
  prescribed-rate loan; the trust's retained gains remain the trust's.
- **21-year clock for alter ego and joint trusts**: under s. 104(4)(b)(iii), the 21-year period counts from the lifetime
  beneficiary's death day (s. 104(4)(a)), so no 21-year deemed disposition occurs before that death.
- **Estate and probate**: trust property transferred during life (s. 73(1.01)) is not the deceased's property at death,
  so it triggers no s. 70(5) final-return disposition and is excluded from the estate information return and probate.
- **Foreign tax under s. 75(2)**: neither the trust nor the contributor can claim a s. 126(1) foreign tax credit on s.
  75(2)-attributed foreign income (s. 104(22.1) requires a s. 104(13)(a) inclusion); foreign tax is deducted under ss.
  20(11) and 20(12) and the net foreign income is reported on the contributor's T3 slip (box 25, box 34 nil).
- **Loans and s. 75(2)**: a genuine loan or fair-value sale is not a gratuitous contribution (*Sommerer v. Canada*, 2012
  FCA 207), so `LOAN` never triggers s. 75(2).
- **s. 75(2) and TOSI**: dividends attributed to a contributor under s. 75(2) are not received by them or included under
  s. 104(13), so they are not split income under s. 120.4(1).

## Conventions

- **Family trust deed**: `INTER_VIVOS_TRUST` is always discretionary, so transfers to it are at FMV (s. 69(1)(b)) and it
  has a 21-year anniversary even if the transferor is 65+ and the sole beneficiary; lifetime-benefit terms require
  `ALTER_EGO_TRUST` or `JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST`.
- **Default allocation**: `EQUAL` pays out all eligible income equally to living non-dependant income beneficiaries
  (keeping income if only dependants remain); `SHARES` pays dependants their named share.
- **Conservative defaults**: omitted `interestValue` defaults to 100% for TOSI related-business tests (and an equal
  share of the remainder for association and s. 251.1(3)(b)); `designatedPersonsExcluded` bars designated persons of any
  plan taxpayer across all corporations held; no rollout occurs by default (rollout dates are fixed `LocalDate` values);
  an outside contributor is presumed alive and resident for s. 107(4.1)(d) and released suspended losses.
- **Interest holdback and cash shortfalls**: loan interest is simple daily interest paid December 31, held back from
  non-s. 75(2) taxable dividends in date order (pro rata across same-day receipts, known dividends and funding draws
  alike). Trust cash may go negative to pay loan interest (warning `TRUST_CASH_SHORT`) rather than invalidating the s.
  74.5(2) exception; loans are not repaid in the plan.
- **Former spouses under s. 56(4.1)**: once a union ends, a former spouse is treated as dealing at arm's length for s.
  56(4.1)(c).
- **Contribution shares and trust residence**: contributions naming a corporation share its holding pro rata by amount
  contributed by the dividend date. A trust's province of residence is the first taxpayer's province that year.
- **Mid-year valuations**: a deemed disposition or rollout before December 31 values corporate shares at the prior year
  end (or current year end if none exists); a December 31 event values them at that year end.
- **Investments and attribution ordering**: cash without `holdings` earns nil; `holdings` without a return rate use
  `annualReturnRate` and trade without year-end rebalancing or loss harvesting. Gains from a year-end payout sale,
  foreign income (except s. 75(2)), net capital losses, and deemed disposition gains are retained in the trust. A
  trust's net capital loss of a year is carried back (s. 111(1)(b), T3A) to the three taxation years before it that it
  filed in the plan, the oldest first, each T3 refiled with it as a later year's loss (the T3 calculator's
  `netCapitalLosses`) wherever that lowers its tax; the earlier years' tax less the refiled tax comes back with the loss
  year's own balance, the year's `lossCarryBack` shows it, and what none of them takes is carried forward. The earlier
  years' rows stay as filed. Carrying back where it saves tax, oldest first, is the planner's choice the law leaves open
  (the taxpayer chooses the years), taken as the recommendation: the refund sooner, and the earliest year is the first
  to fall out of reach. On a minor's payout from a spouse-funded account, the owner's s. 74.3 attribution applies before
  the funding spouse's.
- **Trust trades and T3 indexation**: trust trades feed household/corporate superficial-loss testing across settlement
  rounds (s. 53(1)(f) ACB additions apply at period end; s. 104(4) reacquisition is the day after). T3 brackets index
  with the plan's inflation/stress prices.
- **Last-death valuation**: trust shares are valued in `toHeirs` at their wind-up share untaxed (less unpaid T3 tax),
  since no post-death wind-up of the trust is projected.
- **Dividends on the shares, per share**: a payer's dividends of a day are shared over all the trust's shares of it held
  that day (exact where it holds one class of the payer; the T3 takes its shares of a corporation as one property, one
  cost amount and one value). A closing corporation's pay-up, which the plan books at its closing year's end
  (docs/model/corporations.md), is taken as received on the shares on the closing day, the winding-up's: its dividends
  count toward the cancelled shares, its paid-up capital the proceeds; its cash takes them on the day the plan pays
  them, as every holder's does. A rollout on a closing day comes first, the beneficiary taking its shares' part of the
  pay-up, and the winding-up cancels what the trust kept (docs/model/estate-tax.md).
- **A holding's parts and its winding-up** (the T3's, docs/model/estate-tax.md): a disposition of some of a holding
  takes each part of its `dividendsOnTheShares` pro rata to its shares (identical properties, s. 47(1) averaging their
  cost the same way); shares cancelled on their corporation's winding-up are disposed of at its dissolution, taken on
  the day of the winding-up's distribution (the plan's closing day).
