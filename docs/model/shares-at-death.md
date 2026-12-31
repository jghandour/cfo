# Shares at death

## Scope

- Covered: private-corporation shares held at death (one or two deceased) — deemed disposition at FMV (ITA s. 70(5)) on
  the final return, corporate wind-ups in `windUpYear` (within the estate's first three taxation years), and the
  estate's four ways out (double tax, loss carry-back under s. 164(6), the 50% solution under ss. 164(6) and 83(2), and
  the post-mortem pipeline under ss. 84.1, 88(1), 84(2), and 164(6) closing and winding up NewCo on a single closing day
  within that window), with s. 129(1)(a) dividend refunds and Part III.1 tax settled across all holders; and shares
  passing to the spouse or a spouse trust, rolled over at their cost (s. 70(6)) but for the number of a class's shares
  the legal representative elects to have deemed sold at their value (s. 70(6.2)); and an estate's shares of a
  corporation others hold too redeemed by it (s. 84(3)), the corporation running on.
- Not covered: `src/main/resources/scope/estate-shares-at-death.json` and docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 3(b), 40(1), (2)(g)(ii), (3.3)–(3.61), 47(1), 54 (incl. "proceeds of disposition" (j)), 69(1),
  70(5), (5.3), (6), (6.2), 83(2), 84(2), (3), (9), 84.1(1), (2)(a.1), (2.01)(c), 88(1), 89(1), (14), 104(2), 111(1)(b),
  (3), (8), 112(3.2), 129(1)(a), 148(1), (7), (9), 164(6), 184(2), (3), 185.1, 186(1)(b), (4), 248(1) "graduated rate
  estate", "property", 249(1)(b), (5), 251(1), (2), 251.1(1) (incl. (g)), 251.2(2)(a), 256(7)(a)(i), 257; the
  Interpretation Act s. 33(2); Ontario Insurance Act Part V (ss. 171, 190–197); Ontario Business Corporations Act ss.
  22, 30, 32, 35, 38(3), 221, 238, 241, 244 (`src/test/resources/law/`).
- Forms (`src/test/resources/forms/`): T1 Schedule 3 (lines 13199, 13200; amended T1-ADJ), T3 Schedule 1 (line 3:
  1031/1032 with s. 112(3.2) stop-loss added back; line 20 / 1646 for s. 164(6)), T2054 (lines 100, 340), T2 Schedule 55
  (lines 150, 180, 190), T4013, T4011 (Chapter 4, transfers to a spouse), CRA's page on the deemed disposition of
  capital property (`cra-deemed-disposition-capital-property-2026-01.txt`), and Folio S4-F8-C1 Example 9.
- Final return tax, estate T3 tax, and corporate wind-ups delegate to the personal tax, estate income tax, and corporate
  tax calculators (docs/model/personal-tax.md, estate-tax.md, corporate-tax.md).

## How it works

### Deemed disposition, wind-ups, and the four ways

- Each holding is one deceased's shares of a corporation (`payoutShare` or exact `shares`/`issuedShares`). Shares are
  deemed disposed of immediately before death at FMV (s. 70(5), with corporate-owned life insurance valued under s.
  70(5.3)) on the household's `finalReturns`. Tax on shares is the household's total tax (including any rights or things
  return under s. 70(2)) with the gain less without it; with two deaths in the year, each chooses their way on their own
  gain and the combined household share tax is split pro rata by each deceased's own share tax (keeping each's own if
  their sum is nil or negative).
- A loss on the deemed disposition is less the dividends the deceased received on the shares (s. 112(3)(a): a deemed
  disposition is a disposition, s. 248(1)): less the lesser of the holding's `capitalDividendsReceived` and the loss
  less its `taxableDividendsReceived`, share by share (a fixed claim share worked as a class of its own with its own,
  the residual shares with the rest), reported as `lessDividendsReceived` beside the cost as given. A fixed claim share
  taken in exchange for old shares (an estate freeze's frozen shares, s. 86) counts the old shares' dividends too
  (`oldShareCapitalDividendsReceived`, `oldShareTaxableDividendsReceived`, part of the holding's), what they take off
  the loss beyond its own no more than the old shares' cost immediately before the exchange (`oldShareAdjustedCostBase`;
  s. 112(7), `capital.ShareLoss.ofAnIndividualOnAnExchangedShare`); with the classes taken together, the holding's on
  the same terms, the old shares' figures added up. The capital dividends are given without those s. 112(3.01) leaves
  out: every one an individual receives is a qualified dividend (s. 112(6.1)), and whether (3.01)(a) and (b) hold
  depends on the holdings when each was received and the 365 days before the death, which the request's holding can't
  show, so the figure is the requester's. This is the deceased's only disposition of their own shares on every way: the
  wind-up, the loss carried back, the 50% solution's and the pipeline's sale are the estate's, whose loss is the
  stop-loss rule's (s. 112(3.2)).
- The wind-up and estate dividends occur in `windUpYear` (defaulting to the year of death, refused past the estate's
  first three taxation years under s. 164(6)). The three years are for a death on or after August 12, 2024 (S.C. 2026,
  c. 3, s. 79(2); the first year alone before), which every death here is: the deaths are in the request's year
  (`@HoldersDieInTheYear`), and a year before the first stored one is refused. The estate's T3 (`estateReturn`, GRE
  throughout) includes `estates[].otherIncome` (e.g. CPP death benefit) and the estate's gifts (`donations`) less what
  the deceased's returns deducted (s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii): "to the extent it is not
  otherwise included in determining an amount that is deducted ... in computing any individual's tax payable"): the year
  before's, `donationsClaimedInYearBefore`, and the final return's, each way's own: its line 34000 as that way's filing
  claims it of the deceased's `estateGifts` (their response's `carriedForward.estateGifts` is what it leaves), so a way
  whose gain lets the final return claim more leaves its T3 less. The final returns' `estateGifts` are at most the
  donations less the year before's (`@EstateGiftsWithinDonations`). The T3 claims as `donationsClaimed` gives, every
  way's (s. 118.1(3); one past what the way's returns leave, or past 75% of the T3's net income, taken to it: the
  request's convention, one claim for every way), else as the estate income tax calculator chooses. Where the T3's claim
  still leaves part of the estate's gifts unclaimed (lost, with no later T3 modelled), and `finalReturnElections` does
  not hold that way's final returns, the calculator re-files the way's final returns (and joint filing) with the
  personal tax calculator reserving only what the T3 used (`estateGifts` less the lost part), letting the final return
  (and any separate return of rights or things) raise its claim past the federal tax for provincial credit (Taxation
  Act, 2007 s. 9(21); docs/model/personal-tax.md, Conventions, Gifts claimed at a death), then re-files the T3 on what
  remains; the `WITHOUT_SHARES` baseline is kept unraised so `taxOnShares` reflects the raise caused by the way's T3.
  `estateTax` is incremental over the T3 with that other income alone, whose gifts are what the household's returns
  without the shares leave (a convention: the shares are charged what they add to the final return and the T3 together,
  the gifts on both sides, so the gifts first take the tax on the other income).
- Four ways out for each deceased (all holdings of a deceased take the same way; `cheapest` is least `taxOnShares`):
  - **Double tax**: wind-up dividends taxed in the estate; capital loss on shares (reduced by s. 112(3.2) stop-loss per
    class) stays a net capital loss in the estate.
  - The stop-loss rule on every way is `capital.TrustShareLoss`'s, the estate income tax calculator's own (one rule):
    the dividends received on the shares (s. 112(3.2)(a)(i), (ii)) those the wind-up pays them (s. 84(2); its capital
    dividend under s. 83(2)) and those the estate received on them after the death and before the wind-up
    (`capitalDividendsReceivedByTheEstate`, `taxableDividendsReceivedByTheEstate`, a fixed claim share's class its own
    part, the residual shares the rest), kept or designated to an individual (none to a corporation, partnership or
    trust, (b): docs/model/README.md, Scope), past (a)(iii)'s half (the capital property rules file's
    `capitalDividendStopLossShare`) of the lesser of the loss and the class's gain at death where the shares were
    acquired as a consequence of the death (every way but NewCo's shares). The estate's receipts are given, not worked
    from the corporation's year: its `dividendsPaid` says neither when nor to whom they were paid. Those in the estate's
    taxation year with the wind-up are its T3 income that year too (`estates[].eligibleDividends`,
    `nonEligibleDividends`), with and without the shares' wind-up dividends alike, so `estateTax` takes none of their
    tax. A pipeline holding refuses them: its premise is the sale to NewCo immediately after the death.
  - **Loss carry-back**: such part (up to all) of the estate's net capital loss in the wind-up year (excess of capital
    losses over capital gains, including any gain where returned PUC exceeds death FMV under s. 54(j)) as is elected
    under s. 164(6)(c) (`estates[].lossCarriedBack`, T3 Schedule 1 line 1646) carries back to the final return under s.
    164(6), offsetting the s. 70(5) gain and then other income (an explicit amount past the excess is refused). Each
    way's outcome gives the part elected (`capitalLossesTransferred`) and the deceased the gain at death (`capitalGain`,
    Schedule 3 Part 3 column 5): s. 164(6)(c) deems the part elected the deceased's own capital losses of the year, not
    a change to the shares' rows, so the shares' lines on the final return keep the gain at death and the part elected
    is in line 19700 apart. The engine hands the two to the personal tax request apart: the gain at death added to the
    person's `sharesGainOrLoss`, the part elected to their `capitalLossesTransferred`, and the plan's final return
    likewise, each read from the calculator's figures. Schedule 3 nets them with the year's own gains and losses, so a
    part past the gain makes a net capital loss on the final return; the personal tax calculator carries back to
    `finalReturns.precedingYears`, where they are given, only what the year's loss would be without the part elected (s.
    164(6)(f): docs/model/personal-tax.md, Losses the estate transfers).
  - **50% solution**: elects a separate pre-wind-up capital dividend (T2054 line 100) from nil up to CDA so more of the
    wind-up is taxable dividends and less loss is cut by s. 112(3.2)(a) (with optional partial `lossCarriedBack` under
    s. 164(6)(c)). Because the s. 83(2) election is corporate-wide, co-holders share the same limited wind-up; two
    estates choosing 50% solution on one corporation with conflicting explicit line 100s are refused, and when omitted
    the lower of their individual optima binds.
  - **Post-mortem pipeline (`PIPELINE`)**: available where every holding of the deceased supplies `pipeline` and every
    share of every class of each corporation is held by that deceased alone (and the wind-up year ends after death).
    Immediately after death, the estate sells the shares to a new purchaser corporation (`purchaserCorporationId`,
    NewCo, in the corporation's province) for a promissory note (`note`, s. 84.1(1)(b) D, at most the s. 84.1(1)(b)
    `hardCost` E; a note past the value at death is out of scope, docs/model/README.md) and NewCo shares, together worth
    the shares' value at death (s. 84.1(1)(a) `paidUpCapital` A, at most what NewCo's corporations statute lets it add
    to stated capital, the consideration for its shares, value at death less the note: `CorporationsStatute`, OBCA s.
    24(4) in Ontario; reduced by `(A − B) × C / A` where `B = E − D`, so no s. 84.1 deemed dividend arises; a left-out
    note is chosen no higher than the value less A). `hardCost` E is `max(paidUpCapital, adjustedCostBase)`, the paid-up
    capital immediately before the sale (E(i): the holding's, else the corporation's as it stood at the death,
    `atDeath`, else its year's), where `adjustedCostBase` is death FMV less `valuationDayExcess` (s. 84.1(2)(a.1)(i))
    and `capitalGainsDeductionClaimed` (s. 84.1(2)(a.1)(ii)), floored at zero (s. 257). On the single closing day, the
    corporation (and its subsidiaries) winds up into NewCo under s. 88(1) (`propertyDistributed` cash/payout or in kind
    under s. 88(1)(a) with optional s. 88(1)(d) bump using `atDeath` / `corporations` for `lastAcquiredControl`,
    pro-rated when closing investment cost base is lower), NewCo repays `note` (any shortfall is a nil capital loss
    under s. 40(2)(g)(ii); where a subsidiary's payout can be a refund dollar more, NewCo, short, judges it by what it
    repays: docs/model/conventions.md, a wind-up's payout), and NewCo winds up on the same closing day (s. 84(2); refund
    kept settled). Where `distributedOnWindingUp` is true, NewCo's repayment of the note is funds distributed on
    winding-up under s. 84(2); where false, it is debt principal and only the remaining funds distribute under s. 84(2).
    The sale is a disposition of its own on the estate's Schedule 1, in its first taxation year: proceeds and cost the
    value at death, its loss the sale's `outlaysAndExpenses` (s. 40(1)(a)(i), (b)), deemed nil while NewCo holds the
    shares (s. 40(3.3), (3.4)(a)) but for the part the legal representative elects under s. 164(6) (s. 40(3.61)), the
    rest released when NewCo, deemed to hold them after the corporation's winding-up into it (s. 40(3.5)(c)(ii)), winds
    up in turn (s. 40(3.4)(b)(i)). Where the closing is in the same taxation year the sale's row is in
    `estateDisposition` beside NewCo's; where it is in a later one, the sale's row is `saleDisposition` and the part
    elected from that year `saleCapitalLossesTransferred`, the part released at the closing in `estateDisposition`. On
    NewCo's wind-up, the estate's loss on NewCo shares (cost `valueAtDeath − note` less PUC returned under s. 54(j)) is
    reduced by s. 112(3.2)(a) without the (a)(iii) 50% carve-out (`stopLoss = min(capitalDividend, loss −
    taxableDividends)`, nil at least). Both losses are the estate's from dispositions of `"capital property of the
    estate"`, eligible for s. 164(6)(c) carry-back within the GRE's first three taxation years, year by year (s.
    164(6)(a): the excess of each year's capital losses over its gains): the most transferable is the sale's loss plus
    the closing year's excess had all of it been elected there (`Outcome.capitalLossesTransferable()`). The holding's
    pipeline gives `payoutToEstate` (the note repaid when not distributed on winding-up, plus NewCo's distribution, less
    the outlays) and, the way taken, `paidToEstate` (the same once the refund kept settles); `toHeirs` is the payout
    less the refund kept and `taxOnShares`.

### Holdings passing to the spouse or a spouse trust

- A holding's `passesTo` is the estate (the default: the four ways above), the spouse (`SPOUSE`, s. 70(6)(a)) or a trust
  for them the will creates (`SPOUSE_TRUST`, (b)). The spouse is the other of the deceased's couple in `finalReturns`. A
  holding passing to them isn't wound up: it is one class's shares of one corporation (`shareClassId`, left out the
  residual shares; one holding a class, s. 47(1)), and becomes a row of `rolledOver[deceased]` beside `deceased`, which
  holds only the deceased with a holding passing to the estate.
- s. 70(6) applies (`rollsOver`) where the deceased was resident in Canada immediately before the death
  (`residentInCanadaImmediatelyBeforeDeath`), under (a) the spouse too (`spouseResidentInCanadaImmediatelyBeforeDeath`),
  and the shares vested indefeasibly within 36 months (`vestedIndefeasibly`); each left out is true. Where it applies,
  `subsection70_5ElectedShares` of the class's shares are deemed sold at their value (s. 70(6.2), (5)(a)), the rest at
  their cost (s. 70(6)(d)); where it doesn't, every share is deemed sold at its value and the number moves nothing.
- The shares deemed sold at their value are the row's T1 Schedule 3 Part 3 line: `proceedsOfDisposition` their part of
  the class's value (`fairMarketValue`, `elected × value ÷ shares`), `adjustedCostBase` their part of the class's pooled
  cost (`elected × cost ÷ shares`), `capitalGain` the difference less `lessDividendsReceived`, what s. 112(3)(a) takes
  off a loss: the lesser of the dividends the deceased received on them (`electedSharesCapitalDividendsReceived`) and
  the loss less their taxable dividends (`electedSharesTaxableDividendsReceived`), each left out their part `elected ×
  received ÷ shares` (Conventions), and where s. 70(6) doesn't apply the holding's whole
  (`capital.ShareLoss.ofAnIndividualOnAnExchangedShare`, as an estate holding's: on exchanged shares such as an estate
  freeze's frozen shares, `oldShareCapitalDividendsReceived`, `oldShareTaxableDividendsReceived`, and
  `oldShareAdjustedCostBase` apply s. 112(7)(a)/(b), pro-rated by `elected ÷ shares` when only part of the class is
  elected, capping the extra loss reduction at that part of `oldShareAdjustedCostBase`). The proceeds and cost are
  worked exactly and written at the cent half up; the dividends' parts are working figures, kept exact through s.
  112(3)(a)'s lesser, and the reduction is written at the cent half up, the gain the written loss less it
  (docs/model/conventions.md, A form's precision: the dividends' parts kept exact, the reduction rounded once, at its
  line). The rolled part's cost is the pool less the elected part's, so the parts sum to the pool. `recipientCost`, what
  all the class's shares cost the spouse or the trust, is the row's proceeds plus the rolled part's cost (s. 70(5)(b),
  (6)(d)). With no share at value, only `recipientCost` is written (the deceased's cost) and no value is worked.
- `finalReturns` files the rows' gains with the estate holdings'; `withoutShares` is filed without any. Each deceased's
  `schedule3` writes the shares' T1 Schedule 3 Part 3 totals on the final return as first filed: line 13199
  (`sharesProceeds`) and 13200 (`sharesGainOrLoss`) over their estate holdings (their gain before s. 164(6) carries a
  loss back) and their rows; the return's other dispositions are `finalReturns`' own `sharesGainOrLoss`. With a holding
  passing to the estate too, the estate's ways are worked on the request without the spouse's holdings, its final
  returns carrying the rows' gains on both sides, so `finalReturnTax` stays the ways' measure. A request whose every
  holding passes to the spouse winds nothing up: what only a wind-up reads (`windUpYear`, `corporations`,
  `windUpElections`, `subsidiariesWoundUp`, `precedingYears`, `outsideAssociates`) is refused given, "nothing is wound
  up", and corporations so refused are held to no wind-up's year (their taxation years aren't checked against one); the
  holdings' value is worked from `atDeaths` with their own.
- The number left out is `policy.subsection70_5ElectedShares`' (Conventions), the row's `elections` naming it.

### An estate's shares redeemed (s. 84(3))

- A holding giving `redemption` isn't wound up: the corporation redeems every share of it from the estate on
  `redemption.date`, the day after its year in `corporations` ends, and runs on (s. 84(3); s. 84(9): a disposition to
  the corporation). The corporation's year still gives its `windUp`, its balance at the close, which values the shares;
  the response's `corporations` leaves it out, and its other holders are paid nothing (`otherHoldings[].paid` nil). The
  redemption's day is among the deceased's closings (`closingsOf`), so the estate's taxation year with them holds it.
- The price is the shares' value on the day, worked (Conventions, The price), shared among the holding's classes as a
  wind-up's payout is (fixed claims first); each class is redeemed at a moment of its own, fixed claim classes first,
  its own s. 84(3) dividend: the price past the class's paid-up capital (`sharesPaidUpCapital`, or a fixed claim
  share's; left out, the corporation's by the holding's part). Each class's row names its class (`shareClassId`): a
  claim's, the class it names; the rest of the holding's shares, the one class they are of where the wind-up lists its
  holders' shares by class (every class they hold but the classes of the claims the holding lists a share of), none
  where they are of more than one, and, where the wind-up lists none of theirs, the one class without a redemption value
  if there is one. `redemption.subsection83_2Elected` true elects s. 83(2) on each dividend in full (T2054 line 100,
  `fullAmountElected`): its capital part the lesser of it and the CDA the classes before it leave (`capitalDividend`),
  the excess a separate non-eligible taxable dividend (s. 184(3)(c)); false, the dividend is taxable,
  `eligibleDividendDesignated` of it eligible (s. 89(14)), shared over the classes' dividends by them at the cent, the
  rest non-eligible. The CDA and GRIP are the corporation's at its year's close, its year filed carrying on (the
  corporate tax calculator, its `windUp` left out).
- The estate's proceeds are the price less the dividend (s. 54 "proceeds of disposition" (j)), its cost the value at
  death (s. 70(5)(b)); its loss is cut by s. 112(3.2) class by class (`capital.TrustShareLoss`, (a)(iii)'s half reached:
  acquired on the death, disposed of in the first taxation year), the redemption's dividends counted with
  `capitalDividendsReceivedByTheEstate` and `taxableDividendsReceivedByTheEstate`. Where `affiliatedImmediatelyAfter`,
  the loss past the part carried back under s. 164(6) is nil (s. 40(3.6)(a), (3.61); `lossDenied`), the most carried
  back the excess counted with the loss before s. 40(3.6) (Readings). Each class's row (`RedeemedClass`, and the totals'
  `Redeemed`) writes T3 Schedule 1's line 3 columns: the proceeds as column 2 (`proceedsOfDisposition`, by s. 54
  "proceeds of disposition" and s. 84(9)), the adjusted cost base as column 3 (`adjustedCostBase`) and the gain or loss
  as column 5 (`gainOrLoss`, the form's arithmetic, column 4 nil: the redemption has no outlays; negative for a loss);
  each class's row its column 1 (`yearOfAcquisition`), the year of the death, the estate acquiring the shares
  immediately after it (s. 70(5)(b)). The stop-loss reduction (`stopLossReduction`) and the loss denied (`lossDenied`)
  stay their statutes' fields: column 5 is the form's figure, and line 1031/1032's total adds them back as before.
- The ways: the double tax and the loss carry-back; a deceased with a redeemed holding takes neither the 50% solution
  (its `fiftyPercentSolution` outcome null) nor the pipeline, over all their holdings. The holding's row gives
  `redemption` (`Redeemed`: the totals and a row per class it holds shares of, `classes`: with no residual shares,
  `payoutShare` 0, a row for the rest only where it has a cost, value, paid-up capital or dividends, its shares of no
  claim and no part of the remaining property, voting shares say), `corporationWindUp` null, `paid` the price whole (no
  refund kept: the corporation's refund is its own year's).
- Refused on their fields (`ValidRedemptions`, gathered; docs/model/README.md, Scope), and, once its figures are worked:
  `eligibleDividendDesignated` past the taxable dividends or the GRIP's room; a price the corporations statute forbids
  (`CorporationsStatute`, the corporation's province's: OBCA s. 30(2)(b) for shares not redeemable by their terms, after
  the price its assets' realizable value at least its liabilities and the stated capital left; s. 32(2)(b) for a fixed
  claim's class, at least its liabilities and the claims ranking with or before it); a class redeemed for nothing makes
  no payment, so neither test reaches it.

### Fixed claims, share classes, and other holdings

- Fixed claims (`fixedClaims`: redemption-value classes and frozen values) take the payout first (pro rata by largest
  remainder if short, ranking equally under OBCA s. 22(4)(a)), with residual shares taking the remainder. Where the
  wind-up defines share classes, each claim names its `shareClassId` and class/holder PUC and values come directly from
  the corporate tax wind-up's `windUp.shareClasses[]` (s. 84(2)).
- `otherHoldings` represent non-deceased shareholders (family members, trusts, holding corporations); any unallocated
  portion is an outside holder. Over-allocated holdings, circular corporate ownership, or unmatched subsidiaries are
  refused.

### Given distributions, Part III.1, and refund-kept settlement

- Callers may supply explicit `distributions` (returned PUC, capital, eligible, and non-eligible dividends) instead of
  the calculator's wind-up split while keeping the calculator's FMV at death.
- Eligible dividends exceeding GRIP trigger Part III.1 tax (s. 185.1: 20% on excess after s. 185.1(2) election spread
  across all year eligible dividends, or 30% on artificial designations under s. 89(1)(c) with no election). Part III.1
  tax is a corporate debt deducted before distributions (reported in `partIII1Tax`, not `dividendRefundForgone`).
- Refund-kept settlement: because s. 129(1)(a) refund is corporate-wide on all taxable dividends paid in the year
  (including earlier dividends), each wind-up retains any shortfall between the refund assumed by the way's wind-up and
  the refund actually generated by all holders' dividends (or distributes any surplus within remaining CDA/GRIP room;
  given distributions are never paid more than given, and distributions past corporate means under OBCA s. 38(3) are cut
  back). Shortfalls come off residual shares first (by value), then fixed claims, cutting non-eligible dividends, then
  eligible, then capital dividends, then PUC — iterating in whole cents up to 100 rounds (resolving whole-dollar T2
  2-cycles to the payable side under OBCA s. 38(3); warning `REFUND_KEPT_NOT_SETTLED` if unsettled).
- Subsidiaries settle before holding corporations: a corporate holder's Part IV tax (s. 186(1)(a)/(b)), GRIP, and CDA
  update from actual dividends received (applying payer ss. 185.1(2) and 184(3) elections via `DividendsAsReceived`),
  propagating any shortfall or surplus to its own shareholders.

### Per-filing elections (`windUpElections` and `finalReturnElections`)

- Wind-ups are filed on corporate tax's pure path with per-filing `windUpElections[]` (one entry per group wind-up and
  per 50% solution line 100, corporations ordered subsidiary before parent). Omitted entries default to `policy.windUps`
  (`AS_THE_CORPORATE_TAX`), populated by corporate tax's electing calculator.
- Reported personal filings (each deceased's final return per way, the joint filing for two deaths, and the baseline
  without shares; where no holding passes to the estate, the deceased's final return with their shares passing to the
  spouse, named by `deceasedId` alone, in place of the ways) are filed on personal tax's pure path with
  `finalReturnElections[]` (year of death only; prior-year carry-backs use personal tax's own elections). Omitted
  entries default to `policy.finalReturns` (`AS_THE_PERSONAL_TAX`). Given entries are respected during way-out and
  line-100 trials. A filing whose entry is left out reports each return's marginal rate as personal tax's electing
  calculator does for `finalReturns`: the return a hundred dollars richer chooses again what the request left out (a
  gift claim); one with an entry, with its elections held.

### Subsidiary wind-up routes and carry-backs

- When `subsidiariesWoundUp`, `precedingYears`, or `outsideAssociates` are supplied (or a subsidiary's `payoutShare` is
  omitted), `corporations` must be route-free; `WindUpGroups` assigns each s. 88(1) subsidiary's `propertyDistributed`
  route and `payoutShare`, attaches `outsideAssociates` for business-limit grinds (s. 125(5.1)), and files each group
  with its `precedingYears` for s. 111(1)(b) loss carry-back.

## Readings

- No loss restriction event at death: an estate's acquisition of the deceased's shares is deemed not an acquisition of
  control (s. 256(7)(a)(i)(C)), so s. 111(4)/(5) leave corporate non-capital and net capital losses intact for the
  wind-up.

- **More cash can leave less tax on the shares (double tax)**: the estate's cost is the shares' value immediately before
  the death (s. 70(5)(b)), so where the wind-up returns the estate more paid-up capital than that (a later wind-up of a
  corporation that grew after the death, or a policy's proceeds the death brings, s. 70(5.3)), the estate has a capital
  gain (s. 54, s. 84(2) taking any dividend off). More cash that pays past the paid-up capital pays a deemed dividend
  the capital dividend account can make a capital dividend (s. 83(2), no one's income), the estate's gain a loss that
  dividend grinds (s. 112(3.2)(a)): the gain's tax gone, the tax on the shares lower. Implemented as written; the engine
  and the reference model agree.

- Corporate loss carry-backs flow upward only: each corporation deducts only its own losses (s. 111(1)(b)), affecting
  parent corporations only through changes in connected Part IV tax (s. 186(1)(b)).

- Preferred class redeemed at PUC: takes no s. 84(2) deemed dividend and therefore no capital or eligible dividend.

- Corporate-wide s. 83(2) election: s. 88(2)(b)(i) makes the entire CDA portion of a winding-up dividend one separate
  dividend, so a 50% solution (or excess election under s. 184(2)/(3)) is a separate pre-wind-up dividend within the
  deemed dividend; every share of a class receives the same capital dividend ratio (s. 84(2)).

- **No deemed dividend within s. 84.1 hard cost**: the estate is a trust and an individual (s. 104(2)), non-arm's length
  with NewCo (s. 251(1)(a), (2)(b)(i)) and connected to the operating corporation after the sale (s. 186(4)), and
  non-arm's length with the deceased (s. 251(1)(b), s. 84.1(2.01)(c)). Under s. 84.1(2)(a.1)(ii), the death's s. 70(5)
  gain is a post-1984 disposition on which the estate establishes a nil s. 110.6 capital gains deduction claimed, so
  only prior crystallized gains (`capitalGainsDeductionClaimed`) and V-day excess (`valuationDayExcess`) grind the
  estate's cost base.

- **Note repayment and s. 84(2)**: whether NewCo's repayment of the promissory note is funds distributed `"on the
  winding-up, discontinuance or reorganization of its business"` (s. 84(2)) depends on the series of transactions and
  business activity during the hold, so `distributedOnWindingUp` is an explicit request fact. Unpaid note principal
  gives a nil capital loss (s. 40(2)(g)(ii)) because NewCo does not deal at arm's length with the estate.

- **Pipeline bump and losses (ss. 88(1)(c.2)–(d.3), 256(7)(a))**: the estate is a "specified person" (s.
  88(1)(c.2)(i)(B): related to NewCo, the parent, which it controls); what it acquires on the sale isn't property
  acquired in substitution under s. 88(1)(c)(vi): NewCo's shares issued for the corporation's shares and the note issued
  for them are specified property (s. 88(1)(c.3)(iii), (c.4)(i)(A) and (ii)(A)). While s. 88(1)(d.2) and (d.3) deem
  NewCo to acquire control on the death for the s. 88(1)(c)/(d) bump, s. 256(7)(a)(i)(A)/(C) deem no acquisition of
  control for ss. 88(1.1) and (1.2), leaving OpCo's non-capital and net capital losses intact.

- **NewCo stop-loss and s. 164(6)(a) `"capital property of the estate"`**: NewCo's shares were issued on the s. 84.1
  sale rather than `"acquired as a consequence of the individual's death"`, so s. 112(3.2)(a)(iii)'s 50% carve-out does
  not apply to NewCo's shares (`stopLoss = min(capitalDividend, loss − taxableDividends)`). Because s. 164(6)(a) reaches
  any capital loss where the legal representative `"disposed of capital property of the estate"` within the estate's
  first three taxation years (and s. 40(3.61) overrides s. 40(3.4) for s. 164(6) elections on the sale's loss), both any
  remaining capital loss on NewCo's shares and the sale's loss of its outlays are eligible for s. 164(6)(c) carry-back
  to the final return. NewCo's shares were never the deceased's, but s. 164(6) reaches the estate's capital property,
  not only property of the deceased.

- **The sale's loss, year by year (ss. 40(3.4), (3.61), 164(6)(a), (c))**: the sale is immediately after the death, in
  the estate's first taxation year; its loss there is deemed nil (s. 40(3.4)(a)) but for what's elected (s. 40(3.61)),
  and the rest is the estate's at the closing (s. 40(3.4)(b)(i), (3.5)(c)(ii)). Each year's excess is its own (s.
  164(6)(a), "in the particular year"): where the closing is in a later year, the sale's loss isn't netted against the
  closing year's gains. The closing's year is the one ending on `estates[].taxYearEnd` (Conventions, Wind-up timing and
  estate years); it is a later one than the sale's where it ends more than twelve months after the death, whatever the
  closing day: a year of at most twelve months (s. 249(5)) ending then began after the death. Which year's T3 shows the
  elected part is a convention (Conventions): the tax doesn't move.

- **A within the consideration (corporations statute)**: a corporation adds to a class's stated capital no more than the
  consideration for the shares it issues (OBCA s. 24(4) in Ontario, `CorporationsStatute`); paid-up capital for the Act
  is at most stated capital, so s. 84.1(1)'s A is at most the shares' value at death less the note.

- **Carry-back claims in kind**: NewCo's group's carry-back claims are the request's, made on the corporation's sale of
  its property; winding up in kind into NewCo it sells nothing, so each is cut to what the year's own loss leaves (s.
  111(1)(b), "such portion as the corporation claims"), as the value's are (Conventions, Value at death). As there, the
  cut carries no warning: it shows only as the claims filed (Schedule 4 lines 901 to 913 and 951 to 953 of the
  corporation's year in `corporations` where the deceased takes `PIPELINE`), less than the request's where they were
  more than the year's loss leaves.

- **Shares passing to the spouse: the election is share by share** (s. 70(6.2): "any property of a deceased taxpayer in
  respect of which the taxpayer's legal representative elects"; s. 248(1) "property" includes "a share"; the
  Interpretation Act s. 33(2), the singular includes the plural). Each share is a property, so the representative elects
  any whole number of a class's shares, from none to all (CRA: "property-by-property ... cannot be made on a fraction of
  a single property"); a fraction only where it is all of them.

- **Which shares: the cost pooled, the dividends each share's own**: a deceased's shares of one class are identical,
  each costing the class's pooled cost over its number (s. 47(1)(b)), so the elected shares' cost is
  `elected × cost ÷ shares` whichever they are. s. 47(1) pools the cost alone ("for the purposes of computing ... the
  adjusted cost base"): s. 112(3)(a) counts the dividends "received by the taxpayer on the share", and s. 112(3.01)(b)
  asks of "a share that the taxpayer owned throughout the 365-day period". Where a class was bought at different times,
  which shares are elected changes what comes off their loss, so the holding gives the elected shares' dividends
  received, a fact the law asks (`electedSharesCapitalDividendsReceived`, `electedSharesTaxableDividendsReceived`): at
  most the holding's, all of it where every share is elected, given only where some are and s. 70(6) applies. Shares of
  different classes aren't identical: a holding, and a number, per class.

- **The elected shares are s. 70(5)'s**: s. 70(6)'s (c) and (d) don't apply to them, so they are deemed sold at their
  value immediately before the death and acquired at it (s. 70(5)(a), (b)); the rest roll over at their cost (s.
  70(6)(d)(ii)), s. 69(1)(c) yielding ("Except as expressly otherwise provided"). A loss is the deceased's: the
  superficial loss rule leaves out a disposition s. 70 deems (s. 54 "superficial loss" (c)).

- **A spouse trust's rollover doesn't read the spouse's residence**: s. 70(6)(a) asks the spouse's residence immediately
  before the death; (b), a trust the will creates, asks the deceased's and the trust's immediately after vesting (taken
  as in Canada, docs/model/README.md, Scope), never the spouse's. So `spouseResidentInCanadaImmediatelyBeforeDeath` is
  read on a `SPOUSE` holding alone and refused on a `SPOUSE_TRUST` one.

- **s. 112(3) reaches the elected shares' loss**: "any loss of a taxpayer (other than a trust) from the disposition of a
  share that is capital property", so the deceased's s. 70(5) loss on the shares deemed sold at value is less the
  dividends they received on them, their part of the class's (identical shares, s. 47(1)), worked on all of them as
  share by share.

- **Where elected**: "in the taxpayer's return of income under this Part (other than a return of income filed under
  subsection (2) ...) for the year in which the taxpayer died": the regular final return, never the rights or things
  return, with no prescribed form (the Regulations' Part X is a heading alone). The gain is an excluded amount from
  split income (s. 120.4(1) (c)), takes net capital losses of other years against it (s. 111(2)) and counts for the gift
  limit (s. 118.1(1) "total gifts"), as any final return's gain: the personal tax calculator's.

- **The last death's pipeline isn't ground by it**: s. 84.1(2)(a.1)(ii) grinds the estate's cost by an earlier s.
  40(1)(a)(i) amount "or such lesser amount as is established ... to be the amount in respect of which a deduction under
  section 110.6 was claimed"; the first death's elected gain claims none (no s. 110.6 deduction is modelled,
  docs/model/README.md, Scope: the lifetime capital gains exemption), so `pipeline.capitalGainsDeductionClaimed` stays
  as given.

- **The province follows**: Ontario taxes the federal taxable income; no provincial rule elects, values or costs shares
  at death.

- Dissolved corporate life-insurance beneficiary (Ontario Insurance Act Part V, OBCA): where a corporate beneficiary is
  dissolved before the insured dies, no property existed before death to forfeit (OBCA s. 244(1)), and under Insurance
  Act ss. 194(1)(c), 196(1), 197(1)(a) proceeds revert to the policy owner (or the owner's estate if the owner died
  first), triggering `BENEFICIARY_WOUND_UP`.

- **A redemption** (settled from the stored Act and OBCA): every share of every class the estate holds redeemed is s.
  84(3)'s, "acquired or cancelled in any manner whatever" reaching common shares as it does frozen ones, each class at a
  moment of its own (a separate class "so redeemed", (a), its dividend shared by number, (b)). s. 83(2) elects "in
  respect of the full amount of the dividend": whether, not how much; past the CDA the s. 184(3) election, as the plan
  makes it, the excess a separate taxable dividend on every share alike (non-eligible, docs/model/corporations.md,
  Excessive elections). The redemption's dividends are "received by the trust on the share" for s. 112(3.2)(a)(i), (ii)
  (s. 84(3)(b), 184(3)(d)(ii)). s. 40(3.61) applies s. 40(3.6) "only to the extent that the amount of the loss exceeds
  the portion of the loss to which the election applies", the loss "determined without reference to" (3.6): so what may
  be elected is s. 164(6)(a)'s excess counted with the loss before (3.6), the elected part never denied. Three taxation
  years (T4013 2025, deaths after August 11, 2024). OBCA: a residual class's purchase is s. 30(2)(b)'s test, the
  purchased shares' stated capital deducted (s. 35(1)); a redeemable fixed claim class s. 32(2)(b)'s. s. 89(1)'s
  excessive designation reads the GRIP "at the end of the taxation year" the redemption opens, which the calculator
  can't see (Conventions, The eligible part). A business investment loss (s. 39(1)(c)) is out of scope: the loss is a
  capital loss.

## Conventions

- **Value at death (`sharesFairMarketValue` omitted)**: computed from a hypothetical route-free wind-up of the
  corporations as they stood immediately before each death (`atDeaths` / `atDeath` / `corporations`), taking the s.
  88(1) routes maximizing payout to parents' holders (regardless of the estate's chosen route) and capping s. 83(2)
  elections at that wind-up's deemed dividend (omitting them if death proceeds were removed). Death proceeds on policies
  in force immediately before death are removed from cash (and investments if cash is short, year's additions at cost
  first then pro rata; what neither holds leaves the cash below nil, the corporation then owing more than it held, as s.
  70(5)(a) values it as it stood: a plan's corporation with nothing left pays its costs accrued to a December 31 death,
  booked that day, from the proceeds), and policies in force are valued at CSV under s. 70(5.3) (or `fairMarketValue` if
  arm's-length, defaulting to CSV in the plan) and disposed of under s. 148(7)/(1) (`lifeInsurancePolicyIncome`).
  Same-day deaths treat each other's policies as still in force; a corporation closing on the day of death still stands
  immediately before death (`atDeath` only). Value-year carry-back claims are capped to the value year's own losses
  without refusal or warning (s. 111(1)(a), (b), "such portion as the corporation claims"): the value's wind-up is
  worked for its figure alone, and none of its filings is in the response.

- **A spouse holding's value at death**: where some of its shares are deemed sold at their value, the class's value
  immediately before the death of all the holding's shares is `sharesFairMarketValue` where given; else worked from the
  corporations as they stood (`atDeaths[]` or `atDeath`, never `corporations`, which the request winds up), as the value
  at death above, the class's part of the route-free wind-up: the deceased's shares of the class in its
  `windUp.otherShareholders` where the wind-up gives classes (which must list them, at the holding's `shares`), else the
  holding's part of the residual payout. An entry may give the corporations of its deceased's spouse holdings beside the
  request's, and they may hold `lifeInsurancePolicies` valued for that death. Neither given, the holding is refused on
  `sharesFairMarketValue`. Identical shares are worth the same: the elected part is `elected × value ÷ shares`, no block
  discount or premium.

- **A spouse holding of a corporation the request winds up is refused** (send it on a request of its own): the estate's
  wind-up would wind up the spouse's shares as another holder's, which the request can't cost. A will dividing one
  corporation between the spouse and the estate is two requests, the spouse's shares an other holding of the wind-up's.
  Likewise a spouse who dies in the same request: each death is a request of its own, the first's `recipientCost` the
  second's `sharesAdjustedCostBase` (the plan's convention gives no heir where the spouse doesn't outlive the year,
  docs/model/estates.md, so it never asks).

- **Related-party winding-up dividends (ITA ss. 55(2), (3)(a), (5)(e))**: winding-up dividends within a household's
  corporate group are treated as exempt from s. 55(2) under s. 55(3)(a); s. 55(2)(b) redemption proceeds
  recharacterization and unrelated-party / sibling (s. 55(5)(e)) disqualifications are out of scope
  (`src/main/resources/scope/estate-shares-at-death.json`).

- **Pooled investments bump limit (ITA s. 88(1)(c), (d))**: `WindingUp.bumpLimit` treats a subsidiary's `investments`
  pool as a single non-depreciable capital property owned uninterruptedly since control was last acquired (deducting s.
  88(1)(d)(i.1) dividends paid to the parent), rather than tracking per-lot acquisition-of-control provenance
  (`src/main/resources/scope/estate-shares-at-death.json`).

- **A refused `passesTo` (R0 and R1, docs/testing.md)**: R0 reads it as given, so a holding passing to the spouse whose
  passing is refused (no spouse, the spouse dying in the request, a corporation the request winds up) takes a spouse
  holding's refusals beside it; R1 reads it as the estate's (`passesToTheEstate`), the estate holding's rules then its,
  each field R0 names read as not given. The pipeline's rules read the estate's holdings alone.

- **Dividends received alike on a group's shares**: s. 112(3)(a) takes off a loss "the lesser of" the capital dividends
  "received by the taxpayer on the share" and the loss less the taxable dividends "received by the taxpayer on the
  share": a lesser per share. The request gives a group's dividends received as totals (an estate holding's, a fixed
  claim share's, the elected shares' on a holding passing to the spouse), and each group's are taken as received alike
  on each of its shares; its shares having one loss each (the pooled cost, one value), the group's lesser is then
  exactly the sum of the per-share lessers. A holding passing to the spouse deems sold at value either the elected
  shares alone (their own dividends, the rest rolled over) or, where s. 70(6) doesn't apply, every share, with the
  holding's totals as one group: the elected shares' fields are refused there, so the two groups are never both at
  value. The alternative, dividends by lot (a field per lot of shares), waits for a plan that tracks lots.

- **The elected shares' dividends left out**: their part of the holding's, `elected × received ÷ shares`, each kind:
  exact where every share of the class received the same (bought together), the common case. The alternatives were to
  refuse a number elected short of all without them (every caller then tracing lots), or to take the shares bought first
  (no rule of the Act names an order: the representative names the shares).

- **Where the plan's election sits** (the owner's decision, 2026-12-04): on the holding,
  `Corporation.Holding.sharesElectedOutOfSpousalRollover`, and on a freeze's new shares
  (`Corporation.Freeze.NewShares`), as a non-registered account's holdings carry their
  `electedOutOfSpousalRolloverShare` and properties their `electOutOfSpousalRollover`; on the plan page an advanced
  field of the holding row, as `passesBy`. The alternatives were a list of elections on the deceased, or on the
  corporation by class. A class held only through a trust's distribution can't elect (docs/model/README.md, Scope). A
  corporation doesn't die: s. 70(6.2) has no corporate side.

- **The number left out**: `policy.subsection70_5ElectedShares`, `NOT_ELECTED` (nil), the only one: the owner's decision
  (2026-12-04), the plan electing only what it gives; the alternatives were all of them, or a number searched (the
  optimizer searches it as `SHARES_ROLLOVER_ELECTION`: docs/model/optimizer.md). No search is right for it alone: over
  the plan the first death's tax rises with the number and the last death's falls. A given number is filed as given, no
  election reported.

- **Class value at death**: fixed-claim classes take their redemption value first from the holding's FMV at death (pro
  rata if short), residual shares taking the remainder, for class-by-class s. 112(3.2) stop-loss calculations.

- **Capital and eligible dividend mix**: shared across all classes and holders in proportion to their s. 84(2) deemed
  dividends.

- **Loss carried back (a decision: the precision of `MOST_TO_ESTATE`)**: when `estates[].lossCarriedBack` is omitted on
  a s. 164(6) way, `policy.lossCarriedBack` (`MOST_TO_ESTATE` default, or `IN_FULL`) chooses the part of the estate's
  net capital loss excess carried back (s. 164(6)(c), "such parts ... as the legal representative so elects": the law
  leaves the figure open). `MOST_TO_ESTATE` carries back the whole excess unless a smaller part is proved to leave the
  estate's outcome lower by more than twice its lines' rounding noise, and searches only there. The outcome is the
  estate's whole: the final returns' tax and the T3's in the loss's year, since the T3 claims the gifts the final return
  leaves (s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)), which move with the part carried back, and keeps the
  loss not carried back against its gains but for what s. 40(3.6) denies of it: where a redemption leaves the estate
  affiliated with the corporation, the loss not elected is nil (s. 40(3.6)(a), (3.61)), the part carried back taken from
  it first (A redemption's loss carried back), so a dollar not carried back that s. 40(3.6) would deny is a dollar of
  loss lost, not kept (the outcome reads the gains the T3 files at each part). Less carried back never leaves the T3
  more gains, so the proof below is the same with it. The noise: the deceased's final return's lines ($0.14125, the
  province's lines before its tax reduction counted twice where it's part of the tax), the T3's (the lines its gains
  move, $0.0255, and its gift lines' $0.0456), and what the filing adds (gifts, foreign tax, a pension split, a spouse's
  return, a minimum tax carryover, each preceding year reassessed, a return of rights or things, tuition carried
  forward, a law change to the gains' inclusion). The whole is proved to stand without a search where the T3's gains are
  nil whatever is carried back (with the whole, a net loss) and the final returns leave it never more gifts with less
  carried back (their limit in the year of death the income, "total gifts" (a)(ii); their claim the least taking the
  federal tax to nil, the estate's gifts last: so never less as the income rises): then the T3's tax is never below its
  tax with the whole, so where the final returns' tax is proved never below its value with the whole less the margin
  over the excess (`common.solver.NeverBelow`: its values and the bound between them, a dollar carried back moving it
  under a dollar, split at power-of-two cents so the proofs for one deceased, way, gain at death and filing's entry
  (none, or the one the request gives) are shared by every excess the line 100 search asks, never below the others' tax
  with the whole carried back, the deceased's own never below nil: on that premise the others' tax never falls as the
  deceased's income rises, the spouse amount and the credits transferred only shrinking; so at once where that level is
  at or below it), no part beats the whole by more. That premise isn't taken where the returns can move the claim
  otherwise: a preceding year reassessed, a separate return of rights or things, foreign tax, or a couple's child care,
  medical expenses or pension split; nor where the pipeline's earlier sale leaves the T3 a gain the kept loss offsets.
  Where the estate has no gifts, its T3 reads no part carried back at all (its gains nil whatever is carried back), so
  the final returns' tax alone is proved, whatever their claims do, but where a preceding year is reassessed (that tax
  then never below nil no longer) and without the others' tax under it. There the search (`Optimum.lowest` over every
  cent of the estate's outcome, its slope under two dollars a dollar carried back, ties to the most) finds the least,
  taken where it's lower than the whole by more than the margin; a search that runs out of its 20,000 evaluations (or
  sees its slope fail, as a step in the returns can make it) takes the best it found the same way and warns
  `LOSS_CARRIED_BACK_NOT_SETTLED` with how much lower the outcome could still be, naming the deceased, where it's the
  part reported. Once a proof's shape is seen not to hold, each excess it let stand whole before then warns the same
  where it's the part reported, its miss the outcome's slope over the excess and four times its noise (the whole range's
  bound, as a search seeing its slope fail reports): it was answered on a premise that doesn't hold. Why: the whole
  excess is what a planner files unless less is worth more, and a cent's worth within the returns' own rounding isn't a
  reason to elect less; the proof makes the common case cheap (the line 100 search asks the loss carried back at
  thousands of excesses). Alternatives: the least to the cent (`Optimum.lowest` over every cent within the noise of the
  least, about 10,000 filings a range, at every excess asked); or the former search, a grid of twentieths of the excess
  refined about its best and seeded at the returns' thresholds, on the final returns' tax alone, which proved nothing (a
  dip between its points went unseen, and its answer moved as the grid moved with the excess) and left the T3 out (it
  could carry back less where the T3 then lost more of the gifts than the final return saved). No wind-up year T3 income
  is allocated to beneficiaries (docs/model/README.md, Scope).

- **Given distributions**: paid as given and no more (cash saved on under-distributions offsets lost refund; excess
  refund is not paid out).

- **Choosing `way` and `subsidiariesWoundUp[].propertyDistributed`**: omitted `way` follows `policy.wayOut`
  (`MOST_TO_HEIRS` default, `MOST_TO_ESTATE`, or `LEAST_TAX`), breaking ties by fewest elections (double tax -> loss
  carry-back -> 50% solution -> pipeline; docs/model/conventions.md, Ties between elections). Multiple estates iterate
  best responses (keeping prior choices on ties) for up to 10 rounds, falling back to the first combination of ways, in
  the order of `Way`, that each estate would keep on the others' (refused on `holdings` if none exists). Omitted
  subsidiary `propertyDistributed` routes search all combinations under `policy.propertyDistributed` (`MOST_TO_HEIRS`,
  `MOST_TO_ESTATE`, `LEAST_TAX`), tying in-kind after non-in-kind; elections specific to one route (e.g. positive
  `bumpDesignated`, or subsidiary payout elections) fix that route. For `pipeline`, `pipeline.propertyDistributed` (OpCo
  into NewCo) is chosen in its own step (below), with `atDeathOf(deceased)` (falling back to `corporations`) providing
  `lastAcquiredControl` values. For s. 88(1)(d) bumps on pooled investments, the cost ratio
  `currentCost / costAtControl` (capped at 1) measures the portion still held (also applied when closing investment cost
  base drops below death cost base in a pipeline).

- **50% solution capital dividend (a decision: the precision of `MOST_TO_ESTATE`)**: when T2054 line 100 is omitted,
  `policy.fiftyPercentSolutionCapitalDividend` (`MOST_TO_ESTATE`) elects, of whole cents from nil to floored CDA, the
  one that leaves the estate's own `toHeirs` the most, to within the returns' rounding: the best by the heirs' amount
  (ties to the largest) of the statutory breakpoints, unless some line 100 is proved to leave the heirs more by more
  than the band; then the line 100 that leaves them the most to the cent (ties to largest; warns
  `CAPITAL_DIVIDEND_NOT_SETTLED` if unsettled). The breakpoints are where the law of the heirs' amount turns: nil; the
  whole CDA; the greatest line 100 at which the corporation's funds are still those at nil (past it the refund falls, s.
  129(1)(a): 38⅓% of the taxable dividends below the refundable dividend tax on hand); and for each class the greatest
  at which its s. 112(3.2)(a) reduction is still nil, [½·min(L, G) + max(0, s·D − L)] / s for its loss L, the gain at
  death G, its share s of the deemed dividend D (with the dividends the estate received before, the lesser of them and L
  less the taxable ones in (a)(i), (ii)): each found by halving on the engine's own figures, which move one way as line
  100 rises. The band is twice the search's noise (the cent lines of the final returns and of the T3 that its dividends
  move, what the filing adds, the T3's gift lines where the estate has gifts, its claim's limit moving with its income,
  and its gains lines where a class returns more paid-up capital than its value, else the T3 has no taxable gain at any
  line 100; and two cents for each part a holding's payout is shared in, its payout share under one and each fixed claim
  share, as the parts are cut at the cent: `ElectingSharesAtDeathCalculator.capitalDividendShape`) plus the loss carried
  back's margin (twice the estate's outcome's noise, Loss carried back): within it, a line 100's heirs' amount is
  another's within the returns' rounding, as the loss carried back takes the whole unless a part is proved better by
  more than its margin. The owner's decision (2026-12-07). Why: a planner elects where the law turns, and a few cents'
  rounding is no reason to elect 26 cents past it; proving the breakpoint within the band reads the heirs' amount at few
  line 100s. Alternatives: the line 100 that leaves the most to the cent (the former convention, about 4 to 5 s a search
  with the bound below in the gift scenarios that walk near the top, 10 to 15 s without it); or a round $1 of line 100
  (a grid the law doesn't name). Where the loss carried back is chosen on the premise its whole excess is proved on
  (Loss carried back: the T3's gains nil, the final returns never leaving it more gifts with less carried back, no
  preceding year reassessed), the proof is `Optimum.lowestBounded`: at each line 100 a filing with the whole excess
  carried back (the final returns and the T3, no proof) bounds the heirs' amount whatever part is chosen, by that amount
  plus the final returns' tax there less the least that tax is proved never below over every part from nil to the excess
  and the classes' cents (the T3's tax with less carried back never below its tax with the whole, exactly, on that
  premise), a least proved at one excess serving every line 100 above it (the excess never rising with line 100 but for
  those cents, the least over a range never rising as it grows): kept as a ladder of floors by excess, a new one proved
  only where it could close an interval, at the level the loss carried back proves the whole at, so each proof takes the
  other's parts. The heirs' amount itself is worked only where the bound leaves a line 100 possibly above the anchor by
  more than the band; a floor whose proof's shape is seen to fail leaves the proof unsettled. The bound's shape is the
  search's at twice its slope: the payout falls under 38⅓ cents a dollar of line 100, the T3's tax on the dividends and
  its gifts' limit move it under a dollar, and the gifts the final returns leave it under 20 cents. The heirs' amount's
  own shape has half the loss carried back's margin more noise: as the part chosen flips between the whole and a part
  proved better by more than the margin, the amount can jump by up to it between neighbouring line 100s (the bound, read
  with the whole carried back, has no such jump), so values a cent apart bound the line 100s between them within it. A
  second bound needs no premise and no slope: the heirs' amount is at most the payout plus the tax without the shares
  less that proved least (the T3's tax never below nil, the payout never rising with line 100), from each line 100 up,
  so a range where the shares are taxed nil closes whole. Where an interval's ends are within the bounds' twice noise of
  the target, the heirs' amount is worked at its ends rather than the cents between walked on the bounds. Elsewhere, and
  where the proof doesn't settle, the search below runs and the rule is applied to what it finds. The search
  (`Optimum.lowestLevelled` on the negated heirs' amount, its teeth the corporation's funds distributed) has a level:
  the figures the estate's outcome reads line 100 through (the corporation's wind-up's funds, paid-up capital returned
  and eligible dividend, then the holding's part of them, then the capital dividend paid where the holding has a
  dividend), which move one way as line 100 rises (a dollar more of capital dividend is a dollar less of taxable
  dividend, s. 83(2), 84(2), 89(14), 129(1)(a)), so a range where the holding is paid no dividend closes at once. Its
  floor is a ceiling on the heirs' amount: the payout at line 100 nil (a holder's part never past the whole; the funds
  never rising with line 100) plus the tax owed without the shares (the final returns' and the estate's on its other
  income alone), the estate's tax with the shares never below nil (T3 line 50), and the final returns' never below nil
  (T1 line 43500) or, tighter, never below the least their tax can be with any loss carried back from nil to the most
  the estate's net capital loss can be (s. 164(6)(a), (c): whatever is carried back is within the excess, and the excess
  within the other holdings' gains and losses and the searched one's shares' value at the death); none where a preceding
  year is reassessed (s. 111(1), 118.1(1) "total charitable gifts" (c)(i)(B): a change that can be below nil). That
  least is the full carry-back's tax where the returns have nothing that can make the tax rise as the gain falls, nil
  where the tax is nil with nothing or all of it carried back, and else proved over every cent (`Optimum.lowest`, a
  dollar of loss half a dollar of income and the household's tax moving under two dollars a dollar of it, the final
  returns' cent lines its noise), the least up to any figure read from its evaluations and the bounds between them
  (`LeastUpTo`). With it, each line 100 also bounds the heirs from it up (`floorOnward`): by the least up to the excess
  it leaves, which no greater line 100 raises but for a few cents a class (the loss is the shares' value less the
  paid-up capital returned, which line 100 doesn't move; the s. 112(3.2)(a) stop-loss never falls as a dollar of taxable
  dividend becomes a capital one; each class's parts within a cent by the largest remainder). The least is its own
  search, so it's asked first only where line 100 nil already leaves the heirs the payout (the shares taxed nil) below
  the ceiling at nil, which then can close no range at the best, and otherwise only where the search on the ceiling at
  nil doesn't settle, the search then run again on the tighter ones; either way the settled answer is the same. A range
  at the ceiling whose level moves every cent closes by halving to its last cent (ties to the largest), not at the grid;
  past it, the line 100s whose excess leaves the least above the tax at the best are pruned at once. For given 50%
  distributions, line 100 is derived from the given capital dividend divided by `payoutShare` (no search).

- **Pipeline promissory note**: when `holdings[].pipeline.note` is omitted, `policy.pipelineNote` (`MOST_TO_ESTATE`
  default, the owner's choice; or `UP_TO_THE_HARD_COST`) selects from nil up to `min(hardCost, valueAtDeath,
  valueAtDeath − paidUpCapital)` (picking the greatest note on a tie under `MOST_TO_ESTATE`, or that limit directly
  under `UP_TO_THE_HARD_COST`).

- **The sale's loss elected from its own year first**: where the closing is in a later taxation year than the sale,
  `capitalLossesTransferred` is taken from the sale's year first (`saleCapitalLossesTransferred`, up to its loss), the
  rest from the closing's: every split leaves the same tax, so the convention is presentation only.

- **The pipeline's route** (`pipeline.propertyDistributed` left out) is chosen in an outer step of the electing
  calculator (`PIPELINE_ROUTES`), each route's pipeline outcome worked with its own note, the better kept by
  `policy.propertyDistributed`'s measure, ties not in kind.

- **Wind-up timing and estate years**: estate taxation years are at most 12 months (s. 249(5)), the first beginning at
  the death (s. 249(1)(b)), their day unchanged without the Minister's concurrence: a given `estates[].taxYearEnd`'s
  month and day ends every one of them, the first on its first occurrence on or after the death (`EstateTaxationYears`,
  the T3's count too), so the third taxation year s. 164(6) reaches is the given day's. Where `estates[].taxYearEnd` is
  left out, the calculator takes each the twelve months from the death, the estate's year with the wind-ups the one
  holding the last closing of a corporation the deceased's holdings are in (`EstateTaxationYears.holding`), as the plan
  does with its wind-up day: a convention, the longest year the law allows, the owner's decision (2026-12-04), so the
  calculator and the plan share one rule. The alternative was December 31 of the wind-up's year (or the end of the
  estate's third taxation year where sooner), which the calculator used before: a year the plan never takes, and one
  that could end before the closing it was meant to hold. So the T3 is under the tables of the year that twelve-month
  year ends in, and a pipeline's sale, immediately after the death, is in the closing's year wherever the closing is
  within twelve months of the death, its loss netted with that year's gains under s. 164(6)(a). Left out, a request is
  refused (on `windUpYear`) where that year would be past the estate's third taxation year (a closing after it is in no
  year s. 164(6) reaches), or where it doesn't hold every closing (two corporations closing either side of an
  anniversary of the death: `estates[].taxYearEnd` then gives the year). A given `estates[].taxYearEnd` (a shorter year,
  ending other than at an anniversary, so a closing within twelve months of the death can be in a year after the sale's)
  must hold the closing of each corporation the deceased's holdings are in (its year's end in the wind-up's year):
  ending on or after it and less than twelve months after it, a year of at most twelve months ending later having begun
  after it; one that doesn't is refused on it. The plan winds up corporations `corporationsWoundUpDaysAfterLastDeath`
  days after the last death (default 1 day, max 36 months), and each corporation's last taxation year ends on the
  wind-up day, the closing the calculator reads: its taxation year is its fiscal period (s. 249(1)(a)), the final one
  ending on its dissolution (T4012, lines 060, 061 and 078), and the plan winds up and dissolves on one day. Wound up
  the day after the deaths' December 31, its last year is that January 1 alone (a year of one day: the business limit by
  its days, s. 125(5)(b), the balance due two months after); a later wind-up runs the corporate years to the wind-up day
  (short final year to wind-up day, settling due balances/remittances and pending insurance claims the day before). Not
  s. 88(2)(a)(iv): its year ending immediately before the distribution is "for the purposes of computing" the capital
  dividend account, the capital gains dividend account and pre-1972 capital surplus on hand alone (the paragraph's
  lead-in), and s. 88(2) doesn't reach a subsidiary s. 88(1) winds up into its parent; s. 88(1) ends no year. So the
  plan's estate year with the wind-ups, the twelve months from the death holding the wind-up day, holds each closing.

- **Exact shares in JSON**: `calculator-requests` serializes exact `shares`/`issuedShares` rather than rounded `Rate`
  decimals. Stress-case `lawChanges` are projection-only (refused by `calculator-requests`).

- **A redemption's price**: the holding's part of a route-free winding-up of the corporations as `corporations` gives
  them (its year closed), the value at death's convention on the corporation's state on the day: its policies on the
  deceased at what they paid, not their cash surrender value; no block discount or premium; a fixed claim class its
  claim first. The law fixes no price; one other than the value brings s. 69(1)(b) or 15(1), so none is taken.

- **A redemption's classes**: the holding's classes as the stop-loss rule takes them (a fixed claim share giving its
  cost and paid-up capital a class of its own, else the holding as one), fixed claim classes first; the order moves only
  how a short CDA falls among them. `shareClassId` where the corporation's year names the class (the residual shares'
  where one class without a redemption value).

- **The eligible part**: held to the GRIP's room, the pool at the end of the corporation's year in `corporations` less
  what s. 89(1) "general rate income pool" G takes off the next year's: the eligible dividends it paid in it less their
  excessive designations, at the cent (so a year's dividends designated to raise the pool artificially, (c), take
  nothing off; any past the pool leave no room); the next year's additions only raising it.

- **The corporations statute's figures**: the corporation as its year closed: its assets' realizable value its cash,
  investments at value, policies at their cash surrender value and shares it holds at value, its liabilities the year's
  tax not paid by instalments (`taxPaid`), before any tax a sale would bring; its stated capital of all classes each
  class's account (`windUp.shareClasses[].statedCapital`, or `windUp.statedCapital` for a corporation without classes),
  its paid-up capital where left out: a request gives it where a grind (s. 84.1(1)(a), 85(2.1)) left the paid-up capital
  below it. A redeemed class's shares' stated capital deducted (OBCA s. 35(1): the class's account by the shares
  redeemed over its issued shares) is their paid-up capital and the holding's part of the class's account past the
  class's paid-up capital (a class's paid-up capital its shares' alike, s. 89(1) "paid-up capital" (a)(ii)), class by
  class as s. 35(1) reads, the class's account times the shares' part at the cent (the part past the paid-up capital
  that less their paid-up capital, worked as theirs is, so the two add to it): of a fixed claim's class its share of the
  claim (its holders' shares of the class over its issued, where the claim names it), of each other class (a claim's
  class among them where the holding lists no share of the claim, as its paid-up capital is in the rest) its holders'
  shares of it over its issued, as their paid-up capital is (a holding's part of its classes, not its payout share,
  which reaches the classes with the right to the remaining property together and would take a part of a class it holds
  none of); of the corporation's own account, with no classes, its payout share. A holding with no payout share keeps
  its other shares' row where their account past their paid-up capital isn't nil (voting shares whose paid-up capital a
  grind took to nil), as where they have a value or a paid-up capital: its price is nil, so neither realizable-value
  test reaches it (and it is last), but its stated capital is the s. 35(1) deduction the projection books from the
  class's account (`Redeemed.statedCapital`). The response doesn't write it: `Redeemed.statedCapital` (and each class's)
  is the corporation's bookkeeping, which the projection keeps. The projection sends each class's account where it isn't
  the class's paid-up capital (`shareClasses[].statedCapital` of a plan corporation, docs/model/corporations.md, Stated
  capital): the frozen class's the frozen shares' part of their classes' accounts (OBCA s. 35(4)) less what its
  redemptions deducted (s. 35(1)), the classes they left the rest, the freeze's new shares their consideration (s.
  24(2), their paid-up capital); and the stated capital an earlier estate's redemption deducts is the calculator's
  (`Redeemed.statedCapital`). Classes in the day's order, each after the payments before it. The calculator applies only
  the realizable-value tests, OBCA s. 30(2)(b) and 32(2)(b); (a), paying the liabilities as they become due, is the
  plan's: the price is paid from what the corporation's accounts hold on the day, the rest the run's shortfall
  (`ESTATE_REDEMPTION_SHORT`). A fixed claim's class counts every fixed claim under s. 32(2)(b)(ii) ("rateably with or
  before" its holders): the model ranks the fixed claims equally (Fixed claims, share classes, and other holdings; the
  articles' rights, OBCA s. 22(4)(a), taken as equal), so each ranks rateably with the others, and the residual shares,
  which rank after them, are left out.

- **A redemption's loss carried back**: s. 164(6)(c) elects "such parts of one or more capital losses": the part carried
  back is taken from the losses s. 40(3.6) would deny first (in the holdings' and classes' order), the rest denied,
  since a denied loss is saved only by its election.

- **A redemption's elections left out**: `policy.redemptionCapitalDividend` `MOST_TO_ESTATE` works both (two whole runs,
  every other election chosen in each; not monotone, so neither assumed), keeping the one leaving the redeeming
  deceased's estates the most, on a tie not elected (fewer elections first); one the rest of the request refuses (a
  `lossCarriedBack` given past what it leaves) isn't a choice; a redemption giving `eligibleDividendDesignated` isn't
  elected. `policy.redemptionEligibleDividend` `UP_TO_THE_ROOM` designates the taxable dividends eligible up to the
  room. The row's `elections` names each.

- **A redemption on a year of one day**: `redemption.date` is the day after the corporation's year in `corporations`
  ends, but a year of one day (its start and end the date, its opening the year before's close: what the plan sends for
  an earlier estate's corporations, `windUpYear` the redemption's) redeems on that day itself, as on the day after the
  close before it: the value and the pools on the day are the same.

- **An earlier estate's redemption in the plan** (the owner's decisions, 2026-12-05, each the recommended option, the
  law leaving it open):

  - The day: the day after the year of the death, the day the earlier estate winds up its own corporations, in its first
    taxation year, the claims on the deceased's life in by then; no field. The alternative, a field for the days after
    the death up to the third taxation year, would run the corporation's year with the estate a holder and need the
    price at a state mid-year.
  - Whose measure: the estate's (`policy.wayOut` as for a wind-up; the s. 83(2) election and the eligible part by the
    same measure), one rule with the wind-ups and no search over the run. The alternative, the household's (what the
    pools left in the corporation are worth to the holders left), needs a search over whole runs per choice.
  - The redemption only, no sale: a sale at the value gives the estate no dividend and no loss to carry back, needs the
    holders' cash or brings in an outside holder (docs/model/README.md, Scope).
  - A corporation that can't pay the whole price on the day: the run's shortfall rule (`ESTATE_REDEMPTION_SHORT`), the
    estate's figures at the whole price; the alternative, a note repaid from its cash as it comes, would add a debt kind
    to the corporation's year. A holding corporation, whose value is its subsidiaries', is refused (Scope).
  - No 50% solution on a redemption: its dividend elected whole or not (Scope); the alternatives were two redemptions on
    the day, a number of shares searched, or the shares first exchanged for a class of their own.
- **A freeze in effect by an earlier death**: the plan's freezes take effect the first January 1 on or after their date
  (EventDates), so whether an earlier estate holds part of a frozen corporation (the freeze's new shares issued to
  others) reads that January 1, on or before the death, on the plan it validates as on the one it runs.

- **An earlier estate's affiliation after its redemption** (s. 251.1(1)(g), (b), (3)): delegated to the association
  calculator (`Associations.afterEstateRedemption`) on the day's shareholdings with the estate's redeemed shares
  cancelled and each class's issued shares reduced by them, and with the estate included as a trust whose beneficiaries
  are its heirs in the plan (`estateHeirs`, sharing equally) or, where the will's gift over takes effect
  (`giftOverTakesEffect`), its `giftOverBeneficiaries` weighted by `interestValue` (unvalued sharing equally what the
  given values leave of the whole). This covers direct control, spouse and affiliated-group control (including married
  spouses separated but not divorced), multi-tier corporate control, and trust shareholders (s. 251.1(3) "controlled":
  "directly or indirectly in any manner whatever"; projections/estates/
  earlier-estate-redeemed-through-holding-corporation). Control is read from the votes (de jure); a holder outside the
  plan counts for no one.

- **A redeeming corporation's corporate holders**: sent to the calculator as holders outside the request (its wind-up's
  `otherShareholders`), not as corporations of the request: the redemption pays them nothing and winds nothing up, so no
  corporation holding a redeeming one is added to the call for its Part IV.

## Rounding

- Follows docs/model/conventions.md, A form's precision and Splitting an amount at the cent: T2 lines (refund, Part
  III.1) are whole dollars; T1, T3, and slips are at the cent. The stop-loss reduction (`stopLossReduction`, reported,
  no line of the form) is worked exactly, (a)(iii)'s half included, and written at the cent, half up; Schedule 1's loss
  reads it as written (`capital.TrustShareLoss`, as the estate income tax calculator). Payouts, deemed dividends,
  returned PUC, and dividend kinds are split across holders (deceased, other, outside) using exact share ratios and
  largest remainder (outside holders lose ties; then larger part, then request order). Refund kept and Part III.1 tax
  settle in whole cents; what's kept is shared among the holdings by what's off each one's dividends, the Part III.1 tax
  first, then what's past the corporation's means within what the tax leaves of each one's (`Money.atTheCentWithin`),
  the refund forgone the rest, so no holding's is less than nil; ties between ways and routes are exact to the cent.

## Indexing and years

- Each return reads its own year's tables (estate T3 reads the year its taxation year with the wind-ups ends in,
  `estates[].taxYearEnd` or the twelve months from the death holding the closing); years before the first stored tables
  are refused, and future years index via `inflationRate` or `prices` (docs/model/conventions.md, Published and
  projected years, and indexing).

## In the projection

- **The estate's dividends before the wind-up**: none. Every plan death is on December 31 (docs/model/README.md, Scope)
  and the corporations wind up after it; the years they run past the plan to the wind-up day pay no dividends (only the
  policies' claims come in, `WindUpLosses.runTo`), so `capitalDividendsReceivedByTheEstate`,
  `taxableDividendsReceivedByTheEstate` and the estate's dividends are left out (nil).

- **The years a wind-up's losses carry back to** (`precedingYears`): the plan's filed calendar years before the
  wind-up's, up to three, as they stood when the year before it closed, each corporation's year in them kept where the
  calculator counts it one of its three taxation years before the wind-up's (`CorporateTaxYear.isPrecededBy`, s.
  111(1)(a)), an entry left with none dropped: a June 30 corporation wound up on July 1, 2029 keeps its years ending
  June 30, 2028 and 2027, not 2026's, its fourth. Its year ending in the wind-up's own calendar year before the wind-up
  (June 30, 2029) isn't among them, so its loss doesn't reach that year.

- **First death**: shares go to the surviving spouse who takes them by the will (`findHeir`, transferring future
  dividends, funding, and s. 120.4(1.1)(b) TOSI history), rolled over at cost (s. 70(6)) where the deceased and the
  spouse were each resident in Canada immediately before the death (s. 70(6)'s opening words and (a);
  `ResidenceInCanada.residentImmediatelyBefore`, as accounts and properties read it) and no holding elects
  (`Corporation.Holding.sharesElectedOutOfSpousalRollover`, `Corporation.Freeze.NewShares`' the same, s. 70(6.2)): the
  spouse's cost is then the deceased's, which is the calculator's `recipientCost` with nothing deemed sold (s.
  70(6)(d)(ii)), so nothing is asked (`SharesAtDeathRequestsChecks` asserts it on the scenarios with a first death).

  - **The election** (`sharesElectedOutOfSpousalRollover`): of the holder's shares of the holding's class at their
    death, how many the legal representative elects to have deemed sold at their value; a holder's holdings of one class
    are one pool (s. 47(1)), their numbers adding. Plan validation checks what the plan states: a whole number (or all
    the holder's of the class), at most the class's shares as entered (a freeze's frozen shares: the growth shares it
    froze), refused on a holder who isn't a taxpayer (a trust, a corporation, a dependant: no death in the plan) and on
    a taxpayer with no spouse in the plan. The number filed is `min(entered, held at death)` (a convention: an entered
    number at or past the shares held elects all of them, a fraction included, all the deceased hold). Where the run
    gives no heir (the last death, a spouse dying the same year, a will revoked on separation) every share is s. 70(5)'s
    anyway and the number moves nothing.
  - **The call**: where a holding elects or either spouse isn't resident, the calculator is asked (`SharesAtFirstDeath`,
    `FirstDeathsAsked`), once a death: each class the deceased holds on the death day a holding passing to the spouse
    (`passesTo` `SPOUSE`, its pooled cost, the residence facts), the value from the corporations at the death's year end
    as the run closed them (`atDeaths`), the other holders as `otherHoldings`. A non-resident spouse still takes the
    shares by the will, every share at its value (`rollsOver` false); residence moves only the deceased's disposition
    and the spouse's cost. Residence in the death's year is read immediately before the death, by the TOSI checks as by
    the engine (s. 120.4(1) "specified individual" (a)).
  - **What it reads**: the rows' gain goes on the deceased's final return (line 13200, booked on the day of the death),
    its tax paid from the household's cash with the final balance; the calculator's `finalReturns` aren't read, the run
    files the year itself. The first death's row in `summary.estates` shows that gain as its `sharesGain` (its tax in
    the year's tax rows). Each class's `recipientCost` is what the spouse's shares cost from the year after
    (`Shareholders.inherited`, each of the deceased's holdings of the class its part by their cost as entered), read
    wherever a holding's cost is: the last death's gain, a closing's, a freeze's redemptions and a later freeze's frozen
    shares (s. 86(1)(b)).
  - **A round input**: the corporations close their year after the household files it, so the first deaths' gains and
    costs are a round input (`FirstDeaths`, as `ClosingPayouts` are; docs/model/projection.md, The first death's
    shares): the first run has none, and the payment rounds run again until they settle.
  - **Shares a trust's rollout gave the deceased**: they cost what the trust's year made them cost (s. 107(2)(b), or
    their value where s. 107(4.1) applies, s. 107(2.1)(b)), the trust round before's distributed costs
    (`Shareholders.withCosts`); the trust rounds settle only once those costs are the ones the round ran with. A class
    held so beside an entered holding joins its pool; one held only so can't elect (docs/model/README.md, Scope).
  - **Frozen and new shares**: under an estate freeze, the deceased's frozen shares are a class of their own (the
    holding's number elected of them), those the redemptions to the death left, counted as the redemptions count them
    (in proportion to the value left, so a fraction), costing what the redemptions left of their cost
    (`FrozenShares.atDeath`, the tracker's `costBaseLeftAtDeath`); their new shares another class. What the spouse took
    them at costs the spouse from the day after the death (`FrozenShares.on`: `frozenCostBases`, `newShareCostBases`,
    the new shares' paid-up capital still what was paid), and the redemptions after it count against that cost, the
    frozen slot's `costBaseRemoved` restarting at the death (`FreezeRedemptionTracker`). Every plan death being on
    December 31 (docs/model/README.md, Scope), the day after it is the first of the year from which the spouse's draws
    redeem the deceased's frozen shares (`Freezes.wasted` and the tracker's `canRedeemOthers`, which go by the year), so
    the spouse's cost and the redemptions against it start on the same day. The holdings the freeze froze keep their
    entered cost in `Shareholders.inherited` (the frozen shares' cost is `FrozenShares`'), so no redemption is counted
    twice or missed.

  With no surviving spouse, shares are deemed disposed of (s. 70(5)) and wholly-owned corporations wind up the day
  after; one the estate holds part of redeems its shares that day (the redemption, below). On dissolution, Crown trust
  withholdings and Crown debts rank ahead of up to three months' wages (ITA s. 227(4)/(4.1), OBCA s. 221(1)(b)),
  shareholder debts are called on December 31 (docs/model/shareholder-debts.md), and policies payable to a dissolved
  corporation revert to the owner/estate (Readings).

- **An earlier estate's redemption** (projections/estates/earlier-estate-shares-redeemed,
  earlier-estate-frozen-shares-redeemed): an earlier death's estate with no heir to the shares (`InheritedShares.heir`
  empty, the death before the plan's last year) holding part of a corporation directly (another holder beside it, a
  freeze in effect by the death, its January 1 on or before it, having issued new shares to others) has the corporation
  redeem every share of every class it holds, a freeze's frozen shares left after its redemptions among them, on the day
  it winds its other corporations up, the day after the year of the death (`EarlierEstates.redeeming`; the owner's
  decision 1, 2026-12-05): in the estate's first taxation year (the plan's deaths fall on December 31 and its estates'
  years are twelve months, s. 249(1)(b), (5)), so on the T3 with the CPP death benefit it keeps
  (`DefaultPlanEstates.sameReturn`), s. 164(6) and s. 112(3.2)(a)(iii) reached. What stays refused is in
  docs/model/README.md, Scope. The earlier death's call gives each such holding its `redemption`: the day; the elections
  left to the policies (the way `policy.wayOut` by the estate's measure, the owner's decision 2; the s. 83(2) election
  and the eligible part, `redemptionCapitalDividend`, `redemptionEligibleDividend`); `affiliatedImmediatelyAfter` worked
  from the holders left on the day (`Affiliations.estateAffiliatedAfterRedemption`: delegated to `AssociationCalculator`
  via `Associations.afterEstateRedemption` so multi-tier corporate control, spousal combinations, and trust/group rules
  (s. 251.1(1)(b), (g), (3), s. 256) are evaluated consistently, honouring `giftOverTakesEffect` and
  `giftOverBeneficiaries` weighted by `interestValue`; Conventions). The corporation's year is the one-day year of the
  day, its opening the death year's close (as a wind-up's), which the calculator takes as the day after that close
  (Conventions). The price and parts are read from the death year's close and paid in the next year, so they are a round
  input (`EarlierRedemptions`, as `FirstDeaths`): the first run has none, the estate still a holder; each run after pays
  the price the run before's close gave, the corporation's first payment of its year (`CorporateFlow.EstateRedemption`:
  from its cash-flow account, its other cash, then its investments by value), its parts booked as paid (the paid-up
  capital returned and cancelled, the capital part off the CDA, the s. 184(3) excess a separate non-eligible dividend,
  the eligible part designated, the taxable parts in the dividend refund's year), the estate's holdings gone from the
  day (`Shareholders.redeemed`, each class's paid-up capital less theirs; a dead freezor's frozen slot closed at nil in
  `FreezeRedemptionTracker`). What the accounts can't pay on the day is a shortfall, warned (`ESTATE_REDEMPTION_SHORT`,
  naming the corporation and the estate), the estate's figures at the whole price (the owner's decision 4). The eligible
  part is held to the GRIP's room at the death year's close, though s. 89(1) reads the pool at the end of the year the
  redemption opens: where that year's end finds the designation excessive (its pool fallen), the run elects the
  redemption's part of the excess under s. 185.1(2) as it elects any eligible dividend's (docs/model/corporations.md,
  Excessive elections), a separate non-eligible dividend paid with it; the next call is given the eligible part as
  retyped (`eligibleDividendDesignated`, what was designated less what's elected), s. 83(2) not elected (the only case
  with an eligible part) and the way the call before took given on each of the deceased's holdings
  (`PlanEstates.HeldRedemption`), held from then on, so the retype can't flip the election or the way and the rounds
  settle (a convention); the estates read the call so held. The held eligible part is capped at the taxable part the
  last call worked, so a death year's close moved since can't ask a designation past it. A claim on the deceased's life
  the corporation receives by the day before the redemption at the latest
  (`LifeInsurancePolicy.claimPaidDaysAfterDeath`), so its cash and CDA credit are in the close the price is worked from.
  A price the corporations statute forbids (OBCA s. 30(2)(b), 32(2)(b), the calculator's refusal on the run's figures)
  is the plan's error on the corporation. The estate's figures read the redeemed holding as a wound-up one's, the price
  in place of the payout, its primary will's part by the holders' parts' value under it.

- **Last death**: calls the calculator once per death year (with `atDeath` when wound up later than the day after,
  `lifeInsurancePolicies[]`, fixed claims, and all co-holders, and `pipeline` on every holding when `pipeline` is
  supplied on the plan for a sole-held last death with `purchaserCorporationId` `<corpId>-pipeline` (`-pipeline-2` and
  on where that id is taken) and `outlaysAndExpenses` pro-rated by corporation value) and reads `finalReturns` and
  `estateReturn` directly without refiling (combining the CPP death benefit on the same T3 when wound up in year 1;
  docs/model/estates.md). Under `PIPELINE`, the shares' payout and `paid` are the calculator's `payoutToEstate` and
  `paidToEstate`, the primary will's part shared among the corporation's classes as a wind-up paying it would, each by
  its holdings' passesBy. Shares pass under the secondary will unless `PRIMARY_WILL` (probated at death FMV). Each
  deceased's holding carries the dividends they received on its shares (s. 112(3)(a)): their own holdings'
  `capitalDividendsReceivedBefore` and `taxableDividendsReceivedBefore`, and what the plan's years paid them on the
  corporation's shares through the death (its books' dividends to them and their part of the household's draws as typed
  when paid), less the capital s. 112(3.01) leaves out at the death as a closing's are (`PersonsExcludedDividends`,
  applied after a redemption's s. 84(3) dividend comes off via `DividendsOnClasses.lessRedemptions`, matching a
  closing); shares inherited count only what the deceased received once they were theirs. They're placed on the classes
  the deceased holds at the death as a closing places them (`DividendsOnClasses`, docs/model/corporations.md): one
  declared on a class on that class, one on no class on the class they hold or shared over the classes held that day;
  with a freeze in effect, its classes as they stand at the death (`ShareValues.closingFreezeClasses`), a redemption's
  own s. 84(3) dividend on none of them, and those received on the shares it exchanged (before the plan or in its years
  before the freeze) the frozen shares' old shares' (s. 112(7)), with the old shares' cost the frozen shares left have.
  A fixed claim share's class has those received on it; the rest are the residual shares'; holding no class as entered,
  the holding's. Estate and final-return share taxes (plus any clawed-back CWB) reduce `afterTaxEstate`; dependants' and
  family-trust shares join `familyShares` to form `toHeirs` (docs/model/corporations.md, trusts.md).

## Verification

- Meets docs/model/README.md, How each calculator is verified.
- Published examples (`SharesAtDeathPublishedExamplesTest`, `src/test/resources/published/shares-at-death/`): CRA Folio
  S4-F8-C1 Example 9 (s. 164(6) net capital loss carry-back; BIL omitted). No CRA publication gives worked figures for
  s. 112(3.2) stop-loss, the 50% solution, s. 70(5.3), or post-mortem pipelines (IT-416R3 has none; IT-149R4 uses
  pre-1972 CSOH; archived IT-489R illustrates an individual's inter-vivos s. 84.1 sale rather than an estate post-mortem
  pipeline): n/a for those parts.
- Its comparison with a reference model is retired for its fast pure-JUnit suite without Spring
  (`SharesAtDeathTestUtils` and Layer 2 stubs): `SharesAtDeathCoreOrchestrationTest`,
  `SharesAtDeathValidatorsPart1Test`, `SharesAtDeathValidatorsPart2Test`, `SharesAtDeathPipelineSearchUnitTest`,
  `ElectingSharesAtDeathCalculatorTest`, `PipelineSharesAtDeathTest`, `ChosenWaysTest`, `RefundKeptTest`,
  `DefaultSharesAtDeathRulesTest`, `EstateGiftedSecuritiesTest`, `EstatesYearGainsTest`, `FilingNoiseTest`,
  `ShareCountsTest`, `SharesAtDeathFormLinesTest`, `SharesAtDeathDerivedWindUpsTest`, `SharesAtDeathWorkedExamplesTest`,
  `SharesAtDeathFiftyPercentAndClassesWorkedExamplesTest`, `SharesAtDeathDistributionsWorkedExamplesTest`,
  `SharesAtDeathPipelineWorkedExamplesTest`, `SharesAtDeathPolicyWorkedExamplesTest`,
  `SharesAtDeathSubsidiaryWorkedExamplesTest`, `SharesAtDeathRedemptionWorkedExamplesTest`, and
  `SharesAtDeathSpouseRolloverWorkedExamplesTest` (hand-worked examples and validator refusals run directly through the
  calculator; the endpoint keeps `invalid-fields` for the 400 error-response wire shape), held to >= 95% JaCoCo branch
  coverage (`tools/check.sh`) and PIT mutation testing (docs/testing.md, Coverage and mutation gates). Engine-only
  property and optimality tests (`SharesAtDeathOptimalityTest` and `SharesAtDeathPropertiesTest`) verify optimality and
  statutory invariants across random cases, and `SharesAtDeathRequestsChecks` verifies projection wiring. No publication
  gives figures for a partial s. 70(6.2) election (T4011 and CRA's page on the deemed disposition state the rule alone):
  n/a. The projection's use is hand-checked in `projections/estates/shares-elected-*` and
  `shares-first-death-spouse-abroad` (an election, a freeze's frozen shares before and after its redemptions, a trust's
  rollout's shares, a spouse not resident, a loss deducted on the final return and carried back, s. 111(2)).
