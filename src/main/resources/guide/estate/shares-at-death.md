---
title: "Shares at death"
order: 3
operations:
  - estate-shares-at-death
  - estate-shares-at-death-years
---

The shares at death calculator (the `estate-shares-at-death` tool and `/api/v1/estate/shares-at-death`) compares four
ways to take a private company's shares out at the last death. At death the shares are deemed sold at their value, a
capital gain on the final return; winding the corporation up is then a deemed dividend, taxed twice unless a way avoids
it:

- *Loss carry-back*: the shares are redeemed in the estate's first year and such part (up to all) of its net capital
  loss as is elected carries back to the final return (s. 164(6)(c)).
- *{ref tax/capital/federal.json:capitalDividendStopLossShare as=percent} solution*: the capital dividend kept within
  the stop-loss limit, so more loss can carry back (full or partial under s. 164(6)(c)).
- *Post-mortem pipeline*: where one deceased holds all shares of every class of each of their corporations and the
  wind-up closes after death within the estate's first three taxation years, the estate sells the shares to a new
  corporation (NewCo) under s. 84.1 for a promissory note (up to the lesser of death value and hard cost, net of any
  1971 V-day excess and s. 110.6 gains deductions claimed) and NewCo shares. At closing, the corporation winds up into
  NewCo (s. 88(1)), and NewCo repays the note and winds up on the same closing day (s. 84(2)). Where
  `distributedOnWindingUp` is false, the note repayment is debt principal and only the remaining funds are a winding-up
  distribution; where true (for example, where CRA's advance ruling conditions — carrying on the business for at least a
  year after the sale and repaying the note gradually, *MacDonald*, 2013 FCA 110; *Descarries*, 2014 TCC 75 — are not
  met and s. 84(2) applies to funds distributed on winding-up), the repayment is part of NewCo's s. 84(2) dividend. On
  NewCo's wind-up, s. 112(3.2)(a) applies to any loss on NewCo's shares without the
  {ref tax/capital/federal.json:capitalDividendStopLossShare as=percent} carve-out (since NewCo's shares were issued
  post-death), and any remaining NewCo loss together with the estate's sale outlays (`costs`, released under s.
  40(3.4)(b) or via s. 40(3.61)) may be carried back under s. 164(6)(c).
- *Double tax*: doing nothing.

Shares passing to the spouse or a trust for them aren't wound up: they roll over at their cost (s. 70(6)), and the legal
representative may elect, in the final return, a number of a class's shares to be deemed sold at their value instead (s.
70(6.2)), filling the deceased's low brackets or using a loss, and raising the spouse's cost. Each such holding is one
class's shares; its row shows the elected shares' proceeds, cost and gain on Schedule 3 and what all the class's shares
cost the spouse or the trust; each deceased's Schedule 3 totals for the shares (lines 13199 and 13200, the estate's
holdings' and the spouse's together) are their `schedule3`. Where the deceased or (taking directly) the spouse wasn't
resident in Canada immediately before the death, nothing rolls over: every share is deemed sold at its value.

Enter the deceased's date of death (in the year: the final return is that year's) and other income that year, the
corporation's year up to the wind-up (as in the [Corporate tax](../corporate/corporate.md) calculator), the deceased's
part of the payout, and the shares' cost base, paid-up capital and value. Each way shows the final return's tax (with
the shares' gain, less any loss carried back), the estate's own T3 tax on the wind-up's taxable dividends and its gain
on the shares, the paid-up capital returned past their value, the capital dividend it takes tax-free, the loss carried
back and what the stop-loss rule takes off it, and the tax on the shares: the final return's more than without them,
plus the estate's. The way taken is marked: the one leaving the heirs the most (the payout less the tax on the shares
and the refund the corporation keeps), which needn't be the least tax, also shown. The plan's Overview shows the same
for its last death. It also takes several holdings (a deceased's shares of several corporations, or two deaths in the
year) on the household's final returns, each deceased's holdings taken out the same way and their estate taxed on all
their dividends together; a corporation's fixed claims (preferred classes' redemption values, a freeze's frozen value)
paid before the rest, each holding's shares of a fixed claim's class with their own cost base and paid-up capital, so
the stop-loss rule and the {ref tax/capital/federal.json:capitalDividendStopLossShare as=percent} solution work class by
class, as the law takes each share; where a corporation's wind-up gives its share classes, who each holding is among its
shareholders and other shareholders (a holding's wind-up holders, an other holding's holder), so each one's part is the
corporate tax calculator's class by class (s. 84(2)): a wind-up with classes that doesn't list every holding holding
shares is refused; a wind-up in the next year, within the estate's first; what the wind-ups pay each holding, where it's
known; and the way a holder's shares are taken out, where the estate has chosen one, in place of the most to the heirs;
the capital dividend each holder's 50 percent solution elects on, where it's known; and the corporations' elections each
wind-up is filed with, where they're known.

Not covered: repayment schedules across NewCo's own years after closing, a wind-up after the estate's first three
taxation years, a pre-1972 capital surplus on hand, a capital dividend elected on one class's winding-up dividend and
not another's, and the estate's allocations to its beneficiaries in the wind-up's year.

## Fields

- `SharesAtDeathCalculator.SharesAtDeathRequest.year`: The year of the deceased's death, whose tables the final returns
  and the wind-ups are worked under; left out, the current year.
- `SharesAtDeathCalculator.SharesAtDeathRequest.windUpYear`: The year the corporations wind up and the estate receives
  what they pay, within its first three taxation years, where the loss on the shares carries back (s. 164(6)). Left out,
  the year of death. Not where every holding passes to the spouse: nothing is wound up.
- `SharesAtDeathCalculator.SharesAtDeathRequest.inflationRate`: The rate brackets for years after the latest reference
  data are indexed at. Left out, 0.
- `SharesAtDeathPolicy.wayOut`: How the estate takes a holder's shares out where their holdings name no way: the one
  that leaves the heirs the most (MOST_TO_HEIRS). Left out, the same.
- `SharesAtDeathPolicy.windUps`: How each wind-up's elections (its payout, capital dividend, eligible designation,
  claims, instalments and the rest corporate tax leaves to the corporations) are chosen where windUpElections leaves the
  wind-up out: as the Corporate tax calculator chooses them, by its own policy's defaults (AS_THE_CORPORATE_TAX). Left
  out, the same.
- `SharesAtDeathPolicy.finalReturns`: How each reported final return filing's elections (the pension split, the claims a
  death's returns share, a rights or things return, the losses and gifts claimed) are chosen where finalReturnElections
  leaves the filing out: as the Personal tax calculator chooses them, by the policy the final returns carry
  (AS_THE_PERSONAL_TAX). Left out, the same.
- `SharesAtDeathPolicy.propertyDistributed`: How each subsidiary subsidiariesWoundUp lists without a route winds up into
  its parent: every combination of the routes left out tried, the one leaving the heirs (the estates and the family's
  other holdings) the most, on a tie not in kind first (MOST_TO_HEIRS). The response names each route chosen on the
  subsidiary's corporations year. Left out, the same.
- `SharesAtDeathCalculator.SharesAtDeathRequest.windUpElections`: The corporations' elections each wind-up is filed
  with: each corporation wound up with its subsidiaries, and each 50 percent solution's at its capital dividend. Left
  out, each is chosen by the policy's windUps.
- `SharesAtDeathCalculator.WindUpElections.fiftyPercentSolutionCapitalDividend`: The capital dividend (T2054 line 100)
  of the 50 percent solution this wind-up is filed at, a holding's. Left out, the corporation's whole wind-up.
- `SharesAtDeathCalculator.WindUpElections.corporations`: Each corporation's elections in the wind-up, the corporation's
  subsidiaries before it, as on its return.
- `SharesAtDeathCalculator.SharesAtDeathRequest.finalReturnElections`: The legal representative's elections on each
  final return filing the response reports: each deceased's final return in each way, the joint filing of two deaths in
  the year, and the household's returns without the shares; where every holding passes to the spouse, the deceased's
  final return with them in place of the ways. Each given is filed as given; each left out is chosen by the policy's
  finalReturns, and the response reports each way's on its outcome (finalReturnElections). Given, every filing needs its
  entry, and an entry must give every election the Personal tax calculator would choose that finalReturns doesn't give
  (a gifts claim where there are gifts, a loss claim where there's a loss, the pension split of a couple): one left out
  is refused on the entry, naming its form line.
- `SharesAtDeathCalculator.FinalReturnElections.way`: The way out the deceased's shares are taken in this filing, given
  with `deceasedId` (one of the final returns' people dying in the year who holds shares). Left out with `deceasedId`
  given, where every holding passes to the spouse: the deceased's final return with the shares passing to the spouse.
  Both left out: the joint filing (with `jointly`) or the returns without the shares.
- `SharesAtDeathCalculator.FinalReturnElections.jointly`: True for the joint filing of every deceased's gain the way
  each takes (two deaths in the year), `deceasedId` and `way` left out.
- `SharesAtDeathCalculator.FinalReturnElections.elections`: The filing's elections, as the Personal tax calculator's
  elections: its people and dependants each in the final returns' order. An election the final returns give is every
  filing's, so an entry gives it the same or leaves it out.
- `SharesAtDeathCalculator.SharesAtDeathRequest.subsidiariesWoundUp`: Each s. 88(1) subsidiary of the corporations and
  how it winds up into its parent ({source "ITA s. 88(1)": 90%} of each class its, every other share held at arm's
  length with it): where another holds some of its shares, not in kind (`propertyDistributed` true refused; left out,
  it's paid out), its property distributed only to a parent holding every share. Given (or with `precedingYears` or
  `outsideAssociates`, or with a subsidiary's entry leaving out its `payoutShare`), the corporations are the years
  before any route or carry-back: each subsidiary's entry leaves out its `payoutShare` and `propertyDistributed`,
  refused where it gives either, the route going here and the calculator working the share from it. A subsidiary not
  listed winds up not in kind. Left out, with the other two, the corporations are filed as they stand.
- `SharesAtDeathCalculator.SubsidiaryWoundUp.propertyDistributed`: Whether it distributes its property to its parent on
  the winding-up, each property deemed disposed of at its cost amount (ITA s. 88(1)(a)), rather than selling it and
  paying out; its own `distributedOnWindingUp` says which of the others (overridden where it goes out in kind, and
  refused beside true given). Left out, chosen by the policy's propertyDistributed among the routes it can take (paid
  out where another holds some of its shares), unless a wind-up election given takes only one route: the parent's
  positive `bumpDesignated` for it means in kind, its own `fundsDistributed`, capital dividend or eligible designation
  means paying out before the winding-up; both are refused together.
- `SharesAtDeathCalculator.SharesAtDeathRequest.precedingYears`: Up to three years before the year the corporations wind
  up in, each as last assessed, which each wind-up's non-capital loss and net capital loss carry back to and reassess
  (ITA s. 111(1)(a), (b)).
- `SharesAtDeathCalculator.SharesAtDeathRequest.outsideAssociates`: The corporations the request's are associated with
  that it doesn't hold (ITA s. 125(3), (5.1)), each with its group and the figures the wind-ups' business limits and
  grinds add.
- `SharesAtDeathCalculator.OutsideAssociate.associatedGroup`: The group it is associated in, as the corporations name
  theirs (T2 line 160).
- `SharesAtDeathCalculator.OutsideAssociate.businessLimitShare`: Its percentage of the group's business limit (T2
  Schedule 23, column 5) in the agreement for the calendar year. Left out: where the request's corporations give their
  own percentages, those are taken as the agreement's and this counts as none in the total (ITA s. 125(3)(a)); where the
  policy chooses theirs, the request doesn't know what the agreement assigns it, which isn't the same as 0, and they get
  none (ITA s. 125(2)).
- `SharesAtDeathCalculator.OutsideAssociate.adjustedAggregateInvestmentIncome`: Its adjusted aggregate investment income
  for its year ending in the preceding calendar year (ITA s. 125(7)).
- `SharesAtDeathCalculator.OutsideAssociate.taxableCapital`: Its taxable capital employed in Canada for its last year
  ending in the preceding calendar year (ITA s. 181.2(1)).
- `SharesAtDeathCalculator.SharesAtDeathRequest.atDeath`: The corporations as they stood immediately before the death,
  where they wind up later than the day after it: a holding's value then is worked from them. Left out, from the
  corporations, preceding years and outside associates as given.
- `SharesAtDeathCalculator.SharesAtDeathRequest.atDeaths`: The corporations as they stood immediately before a
  particular deceased's death, where two deaths fall on different days and the corporations stood differently at each
  (ITA s. 70(5)(a)), each of the request's people who died once (its `deceasedId`, required there and refused on
  `atDeath`, which is every death's), each entry as `atDeath`. Left out for a deceased, `atDeath`, else the
  corporations, preceding years and outside associates as given.
- `SharesAtDeathCalculator.AtDeath.windUpYear`: The year they're wound up in for the value: the one their year as they
  stood immediately before the death ends in (each one's year end in it), the year of the death, the one before or the
  next.
- `SharesAtDeathCalculator.AtDeath.corporations`: The request's corporations, each as its year of the death ends, its
  subsidiaries' entries route-free: the death is taken as the year's last day, so each year carries the year's T2
  Schedule 89 rows (`lifeInsurance[]`) its policies name (`lifeInsurancePolicies[].lifeInsuranceId`), their proceeds in
  its cash, and the value takes them out as `lifeInsurancePolicies` says. A corporation wound up into its parent (ITA s.
  88(1)) between this death and the estate's wind-up, so not among the request's corporations, is given here too, as it
  stood then, its parent's `windUp.subsidiaries` listing it: Alex dies February 1, OpCo is wound up into HoldCo June 30
  and Sam dies October 1, so Alex's entry has OpCo and the request's corporations (Sam's) don't. One closing on the day
  of the death stands at it. A corporation whose shares pass to the spouse (not wound up, so not among the request's
  corporations) may be given too, as it stood, for their value at death.
- `SharesAtDeathCalculator.AtDeath.precedingYears`: Up to three of their years before that one, as last assessed then
  (ITA s. 111(1)(a), (b)).
- `SharesAtDeathCalculator.AtDeath.outsideAssociates`: Their associates the request doesn't hold then, as
  `outsideAssociates`.
- `SharesAtDeathCalculator.SharesAtDeathRequest.lifeInsurancePolicies`: The life insurance policies the corporations
  hold immediately before the death. A holding's value then takes each policy on the deceased, or on another individual
  not at arm's length with them, at its cash surrender value (ITA s. 70(5.3)), not the proceeds the death brings. A
  policy of a corporation wound up into its parent between a death and the estate's wind-up (given on that death's
  `atDeaths` entry) names it too, and is valued at that death alone: refused where that deceased holds no shares. A
  policy still in force when the estate winds the corporation up (its insured alive) goes on the corporation's own year
  too, its figures then (`corporations[].windUp.lifeInsurancePolicies`): the wind-up disposes of it, distributing it at
  its value with its cash surrender value over its basis the corporation's income (ITA s. 148(7), (1)). An `atDeath` or
  `atDeaths` entry's year takes none: its policies are these.
- `SharesAtDeathCalculator.LifeInsurancePolicy.cashSurrenderValue`: Its cash surrender value immediately before the
  death, without regard to policy loans (ITA s. 148(9)), from the insurer's statement: nil for a term policy. Left out,
  0.
- `SharesAtDeathCalculator.LifeInsurancePolicy.adjustedCostBasis`: Its adjusted cost basis to the corporation
  immediately before the death (ITA s. 148(9)), from the insurer's statement. The value at death winds the corporation
  up as it stood, disposing of the policy: its cash surrender value over this basis is the income of the corporation
  disposing of it (ITA s. 148(7), (1)), and a subsidiary distributing it to its parent under s. 88(1) passes it at this
  basis (its cost amount, s. 88(1)(a)(iii)), which the bump reads. Required on a policy in force, with a cash surrender
  value or none (a term-100 policy too), refused on one paid out before the death.
- `SharesAtDeathCalculator.LifeInsurancePolicy.insuredDateOfDeath`: The day its insured died, where they aren't one of
  the request's people who died (whose final return gives it) and the corporation received proceeds under it in the
  year: a policy whose insured died the day of a holder's death or later was in force immediately before it (ITA s.
  70(5.3)), one whose insured died earlier was paid out, its proceeds the corporation's cash. Required there, refused
  elsewhere.
- `SharesAtDeathCalculator.LifeInsurancePolicy.lifeInsuranceId`: The `id` of the row (`lifeInsurance[]`) of its
  corporation's T2 Schedule 89 for its year of the death on which the corporation received proceeds under it on the
  insured's death, in its cash: `atDeath`'s year where it's given, else `corporations`', or, where those open after the
  death (a wind-up the day after a death on the year's last day), the year of the death among `precedingYears`, which
  they open with. The proceeds are its line 354, their capital dividend account credit their excess over its line 353
  adjusted cost basis (ITA s. 89(1) "capital dividend account" (d)). The value takes them out where the death brings
  them: out of the cash, and where the cash can't hold them out of the investments, as bought with them in the year at
  their cost (a convention); what neither holds leaves the cash below nil, the corporation owing more than it held
  immediately before the death. Left out, no proceeds received in the year; one naming no row of that year is refused.
- `SharesAtDeathCalculator.LifeInsurancePolicy.notAtArmsLengthWith`: The request's deceased the insured, another
  individual, didn't deal at arm's length with at their death or when the policy was issued (ITA s. 251(1): related
  persons, a spouse or child among them), by their ids: s. 70(5.3) values the policy at its cash surrender value in each
  one's shares. Left out, none.
- `SharesAtDeathCalculator.LifeInsurancePolicy.atDeaths`: Its figures immediately before a particular deceased's death,
  where two deaths fall on different days and its figures then differ (ITA s. 70(5.3): "immediately before the
  particular individual died"), each of the request's people who died once, whose value reads the policy's corporation
  (a holder of shares, the corporation standing at their death). Left out, or a figure left out, the policy's own.
- `SharesAtDeathCalculator.PolicyAtDeath.cashSurrenderValue`: As the policy's `cashSurrenderValue`, immediately before
  this death (ITA s. 148(9)). Left out, the policy's.
- `SharesAtDeathCalculator.PolicyAtDeath.adjustedCostBasis`: As the policy's `adjustedCostBasis`, immediately before
  this death (ITA s. 148(9)). Left out, the policy's; refused where the policy was paid out before this death.
- `SharesAtDeathCalculator.PolicyAtDeath.fairMarketValue`: As the policy's `fairMarketValue`, immediately before this
  death (ITA s. 70(5)(a)). Left out, the policy's; refused where s. 70(5.3) values the policy at its cash surrender
  value for this death, or it was paid out before it, and below its cash surrender value immediately before this death
  (s. 148(9)).
- `SharesAtDeathCalculator.LifeInsurancePolicy.fairMarketValue`: Its fair market value immediately before the death (ITA
  s. 70(5)(a)), for a policy in force on an individual at arm's length with a deceased, which s. 70(5.3) doesn't reach
  for them: required there, refused on any other, and refused below its cash surrender value at a death whose value
  reads it (what its surrender pays immediately before that death, s. 148(9); an `atDeaths` entry's where it gives one):
  a death s. 70(5.3) reaches reads no fair market value, so its cash surrender value then doesn't bound it.
- `SharesAtDeathPolicy.fiftyPercentSolutionCapitalDividend`: How a holding's 50 percent solution capital dividend is
  chosen where it names none: the whole cent, from none to the corporation's capital dividend account, that leaves the
  estate the most (MOST_TO_ESTATE). Left out, the same.
- `SharesAtDeathPolicy.lossCarriedBack`: How much of the estate's net capital loss in the wind-up's year carries back to
  the deceased's final return (ITA s. 164(6)(c)) where `estates[].lossCarriedBack` is left out: all of the net capital
  loss excess unless a smaller part leaves the estate (its final returns' tax and its T3's together) more by more than
  the returns' rounding, then the part leaving it the most (MOST_TO_ESTATE; where its search runs out, the best it
  found, with the warning LOSS_CARRIED_BACK_NOT_SETTLED), or all of the excess (IN_FULL). Left out, MOST_TO_ESTATE.
- `SharesAtDeathCalculator.Estate.eligibleDividends`: The eligible dividends the estate received in its taxation year
  with the wind-up, before it, on the shares or on others (actual amounts, from its T5 slips), all its own: its T3
  income that year beside the wind-up's dividends, taxed whichever way the shares go. Left out, 0.
- `SharesAtDeathCalculator.Estate.nonEligibleDividends`: The same of its dividends other than eligible dividends. Left
  out, 0.
- `SharesAtDeathCalculator.Estate.donations`: The estate's gifts to charities its T3 with the wind-up may claim: those
  of that year and the five before not yet deducted, and a will's gifts (the estate's, made within
  {source "ITA s. 118.1(5.1)": 60} months of the death) of a later year while it's a graduated rate estate (ITA s.
  118.1(1) "total charitable gifts" (c)(ii), (5), (5.1)), from the charities' receipts. Left out, 0.
- `SharesAtDeathCalculator.Estate.donationsClaimedInYearBefore`: Of the donations, the will's gifts the deceased's
  return for the year before their death deducted, carried back to it from the final return where `finalReturns` doesn't
  reassess that year itself: no T3 of the estate's claims them too (s. 118.1(1) "total charitable gifts" (c)(i)(C)).
  What the final return deducts is each way's own: its line 34000 takes the deceased's `estateGifts` (at most the
  donations less these) after their other gifts, and what it leaves is the T3's. At most the donations. Left out, 0.
- `SharesAtDeathCalculator.Estate.donationsClaimed`: Of the donations left after the year before's, the amount the T3
  claims (T3 Schedule 11A line 11125, s. 118.1(3)), on every way's T3; one past what the way's final return leaves, or
  past {source "ITA s. 118.1(1) \"total gifts\" (a)": 75%} of the T3's net income, is taken to it, the rest carried
  forward. Refused past the donations less `donationsClaimedInYearBefore`. Left out, the claim leaving the T3's tax
  least, and of those the least.
- `SharesAtDeathCalculator.Estate.lossCarriedBack`: The part of the estate's net capital loss in the wind-up's year
  elected under s. 164(6)(c) to carry back to the deceased's final return (T3 Schedule 1 line 1646), within the excess
  of the estate's capital losses over its capital gains (refused past that excess). Left out, chosen by
  `policy.lossCarriedBack`.
- `SharesAtDeathCalculator.Estate.taxYearEnd`: The last day of the estate's taxation year with the wind-ups (each of its
  taxation years at most twelve months, the first from the death, ITA s. 249(1)(b), (5)), holding the closing of each
  corporation the deceased's shares are in: its T3 is under the tables of the year it ends in, and a pipeline's sale,
  immediately after the death, is in the same year only where it ends within twelve months of the death. Left out, the
  twelve months from the death that hold the last closing, as in the plan; refused where those are past the estate's
  third taxation year, or don't hold every closing (then give it).
- `SharesAtDeathPolicy.pipelineNote`: How the promissory note D (ITA s. 84.1(1)(b)) of a post-mortem pipeline is chosen
  when left out: the whole cent from nil to min(E, value at death) leaving the estate the most, picking the greatest
  note on a tie (`MOST_TO_ESTATE`), or the greatest permitted note (`UP_TO_THE_HARD_COST`). Left out, `MOST_TO_ESTATE`.
- `SharesAtDeathCalculator.Holding.Pipeline.purchaserCorporationId`: The identifier of the estate's new purchaser
  corporation (NewCo) for the s. 84.1 sale, distinct from the request's corporations.
- `SharesAtDeathCalculator.Holding.Pipeline.distributedOnWindingUp`: Whether NewCo's repayment of the promissory note is
  funds distributed on the winding-up, discontinuance, or reorganization of its business under ITA s. 84(2) (a fact of
  the series of transactions; CRA advance rulings look to carrying on business for at least a year and gradual
  repayment).
- `SharesAtDeathCalculator.Holding.Pipeline.note`: Promissory note D (ITA s. 84.1(1)(b)) issued by NewCo, at most the
  hard cost E; a note past the shares' value at death isn't covered. Left out, chosen by `policy.pipelineNote`, no
  higher than the value at death less `paidUpCapital`.
- `SharesAtDeathCalculator.Holding.Pipeline.paidUpCapital`: Paid-up capital increase A (ITA s. 84.1(1)) added on NewCo's
  new shares issued on the sale, at most the consideration for them, the shares' value at death less the note (what
  NewCo's corporations statute lets it add to stated capital). Left out, 0.
- `SharesAtDeathCalculator.Holding.Pipeline.valuationDayExcess`: Valuation-day excess (ITA s. 84.1(2)(a.1)(i)) reducing
  the estate's hard-cost adjusted cost base where the share (or a substituted share) was held at the end of 1971. Left
  out, 0.
- `SharesAtDeathCalculator.Holding.Pipeline.capitalGainsDeductionClaimed`: Prior post-1984 gains or lesser s. 110.6
  capital gains deduction amounts claimed (ITA s. 84.1(2)(a.1)(ii)) reducing the estate's hard-cost adjusted cost base.
  Left out, 0.
- `SharesAtDeathCalculator.Holding.Pipeline.propertyDistributed`: Whether the corporation distributes its property in
  kind to NewCo under s. 88(1)(a) on its winding-up rather than selling it and paying out. Left out, chosen by
  `policy.propertyDistributed`.
- `SharesAtDeathCalculator.Holding.Pipeline.outlaysAndExpenses`: The estate's outlays and expenses on the sale of the
  shares to NewCo (ITA s. 40(1)(a)(i)): the sale's own disposition, in the estate's first taxation year, its loss
  suspended (s. 40(3.4)(a)) and released on NewCo's wind-up (s. 40(3.4)(b)) but for what's carried back under s. 164(6)
  (s. 40(3.61)). Left out, 0.
- `SharesAtDeathCalculator.Holding.payoutShare`: The shares' part of what the wind-up pays out after the corporation's
  fixed claims; their dividend is the same part of the excess over the paid-up capital, at most what they're paid, each
  kind within it (s. 84(2)). Mutually exclusive with `shares` and `issuedShares`; left out without them, all of it. Not
  on shares passing to the spouse, which are counted by number.
- `SharesAtDeathCalculator.Holding.shares`: The holder's shares of the classes with the right to the corporation's
  remaining property on a winding-up (s. 84(2)), given with `issuedShares` in place of `payoutShare` so the ratio is
  exact in JSON.
- `SharesAtDeathCalculator.Holding.issuedShares`: The total issued shares of those residual classes, given with
  `shares`.
- `SharesAtDeathCalculator.Holding.sharesAdjustedCostBase`: The shares' adjusted cost base (the final return's Schedule
  3, Part 3 column 3). Left out, 0.
- `SharesAtDeathCalculator.Holding.capitalDividendsReceived`: The capital dividends the deceased received on the shares
  (those s. 83(2) elected on and s. 83(2.1) didn't deem taxable), without those s. 112(3.01) leaves out: received while
  they and those they don't deal with at arm's length owned {source "Income Tax Act s. 112(3.01)(a)": 5%} or less of
  each class, on shares owned throughout the {source "Income Tax Act s. 112(3.01)(b)": 365} days before the death. A
  loss at death is less the lesser of these and the loss less the taxable dividends (s. 112(3)(a)); on shares passing to
  the spouse, the elected shares take theirs (`electedSharesCapitalDividendsReceived`), and all of them where every
  share is deemed sold at its value. From the shareholder's records of dividends paid (T5 slips; the corporation's T2054
  elections). Left out, 0.
- `SharesAtDeathCalculator.Holding.taxableDividendsReceived`: Every taxable dividend the deceased received on the shares
  (their T5 slips' actual amounts, not grossed up). Left out, 0.
- `SharesAtDeathCalculator.Holding.capitalDividendsReceivedByTheEstate`: The capital dividends the deceased's estate
  received on the shares after the death and before the wind-up (s. 112(3.2)(a)(i)): with the wind-up's own, the
  stop-loss rule takes them off the estate's loss on the shares. From the estate's records (T5 slips; the corporation's
  T2054 elections). Not with `pipeline`: the estate sells the shares to NewCo immediately after the death; nor on shares
  passing to the spouse, which the estate never holds. Left out, 0.
- `SharesAtDeathCalculator.Holding.taxableDividendsReceivedByTheEstate`: Every taxable dividend the estate received on
  the shares after the death and before the wind-up (actual amounts), kept or designated to an individual beneficiary
  (s. 112(3.2)(a)(ii)). Those in the estate's taxation year with the wind-up are also its income that year:
  `estates[].eligibleDividends` and `nonEligibleDividends`. Not with `pipeline`, nor on shares passing to the spouse.
  Left out, 0.
- `SharesAtDeathCalculator.Holding.sharesFairMarketValue`: The shares' fair market value immediately before the death
  (s. 70(5)), a corporation's policies on the deceased at their cash surrender value (s. 70(5.3)). Left out, their part
  of what the wind-up pays out; with `atDeath`, `lifeInsurancePolicies` or the routes written, their part of the
  route-free wind-up of the corporations as they stood immediately before the death paying the parents' holders the
  most, each policy at its value then. On shares passing to the spouse, needed only where some are deemed sold at their
  value, and worked only from the corporations as they stood (`atDeath`, `atDeaths`): the deceased's part of the class.
- `SharesAtDeathCalculator.Holding.passesTo`: Who takes the shares under the will: the estate, which winds the
  corporation up (the four ways), or the spouse (`SPOUSE`) or a trust for them the will creates (`SPOUSE_TRUST`), whose
  shares roll over at their cost (s. 70(6)) and aren't wound up: a corporation the request winds up can't pass to them
  (send the spouse's shares on a request of their own), and a request whose every holding passes to them winds nothing
  up: no `corporations`, `windUpYear`, `windUpElections`, `subsidiariesWoundUp`, `precedingYears` or
  `outsideAssociates`. The spouse is the other of the couple in `finalReturns`; dying in the year too, each death is a
  request of its own. Left out, the estate.
- `SharesAtDeathCalculator.Holding.vestedIndefeasibly`: Whether the shares are shown, within 36 months of the death, to
  have vested indefeasibly in the spouse or the trust (s. 70(6)): the rollover needs it. Only on shares passing to them.
  Left out, true.
- `SharesAtDeathCalculator.Holding.residentInCanadaImmediatelyBeforeDeath`: Whether the deceased was resident in Canada
  immediately before the death (s. 70(6)); not, nothing rolls over, every share deemed sold at its value. The same on
  each of the deceased's holdings passing to the spouse; only on those. Left out, resident.
- `SharesAtDeathCalculator.Holding.spouseResidentInCanadaImmediatelyBeforeDeath`: Whether the spouse was resident in
  Canada immediately before the death (s. 70(6)(a)); not, shares passing to the spouse don't roll over. Only on shares
  passing to the spouse: a spouse trust's rollover doesn't read it (s. 70(6)(b) asks the trust's residence, taken as in
  Canada). Left out, resident.
- `SharesAtDeathCalculator.Holding.shareClassId`: The class of the shares passing to the spouse: one class's shares are
  one pool, each share costing their average (s. 47(1)), so a deceased's shares of several classes are a holding each.
  Needed where the corporation as it stood at the death (`atDeath`, `atDeaths`) gives its share classes; its
  `windUp.otherShareholders` must then list the deceased's shares of the class, `shares` that number. Left out, the
  corporation's residual shares. Not on shares passing to the estate, whose holding is all the deceased's shares of the
  corporation (a fixed class in `fixedClaimShares`).
- `SharesAtDeathCalculator.Holding.subsection70_5ElectedShares`: Of the shares passing to the spouse, how many the legal
  representative elects in the final return to have deemed sold at their value instead of rolled over at cost (s.
  70(6.2)): each share is a property, so a whole number (a fraction only where it is all of them), with the holding's
  `shares`. The elected shares' proceeds and cost (their part of the class's) go on Schedule 3 and the spouse's cost of
  them is their value. Needs their value: `sharesFairMarketValue`, or the corporation as it stood at the death. Left
  out, the policy's (none).
- `SharesAtDeathCalculator.Holding.electedSharesCapitalDividendsReceived`: Of `capitalDividendsReceived`, those received
  on the shares elected, which come off their loss (s. 112(3)(a): the dividends "on the share"). The shares' cost is
  pooled (s. 47(1)) but their dividends aren't: where the class was bought at different times, the shares bought before
  a dividend received it and the later ones didn't, so which shares the legal representative names matters. From the
  shareholder's records of when each lot was bought and each dividend paid. Only where some, not none, are elected and
  the shares roll over; all of them where every share is. Left out, their part, the elected over the holding's `shares`.
- `SharesAtDeathCalculator.Holding.electedSharesTaxableDividendsReceived`: Of `taxableDividendsReceived`, those received
  on the shares elected, as `electedSharesCapitalDividendsReceived`. Left out, their part.
- `SharesAtDeathCalculator.Holding.oldShareCapitalDividendsReceived`: On a holding passing to the spouse or a spouse
  trust whose shares were acquired in exchange for old shares (an estate freeze's frozen shares, s. 86; or under s. 51,
  85.1 or 87), the capital dividends received on the old shares (s. 112(7)(a)), apart from `capitalDividendsReceived`:
  what they take off a loss is no more than `oldShareAdjustedCostBase` ((7)(b)), pro-rated by `elected ÷ shares` when
  part of the class is elected. Left out, 0.
- `SharesAtDeathCalculator.Holding.oldShareTaxableDividendsReceived`: The taxable dividends received on the old shares,
  as `oldShareCapitalDividendsReceived` (s. 112(7)(a)), apart from `taxableDividendsReceived`. Left out, 0.
- `SharesAtDeathCalculator.Holding.oldShareAdjustedCostBase`: The old shares' adjusted cost base immediately before the
  exchange, capping what the old shares' dividends take off a loss on a holding passing to the spouse or a spouse trust
  (s. 112(7)(b)); required when `oldShareCapitalDividendsReceived` or `oldShareTaxableDividendsReceived` is positive.
- `SharesAtDeathPolicy.redemptionCapitalDividend`: How a redemption's s. 83(2) election is chosen where it's left out:
  `MOST_TO_ESTATE`, elected or not, whichever leaves the estate more (on a tie, not elected).
- `SharesAtDeathPolicy.redemptionEligibleDividend`: How much of a redemption's taxable dividends not elected is
  designated eligible where it's left out: `UP_TO_THE_ROOM`, up to the general rate income pool's room.
- `SharesAtDeathPolicy.subsection70_5ElectedShares`: How many of a class's shares passing to the spouse are elected out
  of the rollover where the holding leaves it out: `NOT_ELECTED`, none.
- `SharesAtDeathCalculator.Holding.sharesPaidUpCapital`: The shares' paid-up capital, which the wind-up returns to the
  estate tax-free (s. 84(2)), or the redemption (s. 84(3)). Left out, the corporation's by payoutShare. Where the
  corporation's wind-up gives its share classes, left out: its wind-up holders' part of each class's paid-up capital by
  their shares, at the cent, summed (s. 89(1)), is worked from them.
- `SharesAtDeathCalculator.Holding.way`: The way the estate takes the holder's shares out, a planner's choice the same
  for each of their holdings: the loss carry-back, the 50 percent solution, the post-mortem pipeline (where `pipeline`
  is given), or the double tax. Left out, the request's policy's.
- `SharesAtDeathCalculator.Holding.fiftyPercentSolutionCapitalDividend`: The capital dividend the corporation elects on
  (s. 83(2), T2054 line 100) in its wind-up where the holder's estate takes the 50 percent solution (on a separate
  dividend declared before the winding-up where below or past the CDA, within the wind-up's deemed dividend; refused
  where the wind-up distributes nothing, and two estates taking the 50 percent solution on the same corporation must
  name the same amount): past the capital dividend account, the excess bears Part III tax (s. 184(2)). Not with the
  corporation's own capitalDividendElected. Left out, worked back from the 50 percent solution's distributions where
  they're given, else the request's policy's.
- `SharesAtDeathCalculator.Holding.redemption`: The corporation redeems every share of the holding from the estate (s.
  84(3)) and runs on with its other holders, rather than winding up: the price the shares' value on the day, worked from
  the corporation's year in `corporations` as it closed (its `windUp` its balance then), each class its own deemed
  dividend, fixed claim classes first. Not on a corporation all the deceased's (wound up), nor with the pipeline or the
  50 percent solution. Refused where the corporations statute forbids the payment: a residual class's where after it the
  corporation's realizable value would be less than its liabilities and the stated capital left (its `windUp`'s
  `statedCapital`, its paid-up capital where left out, less the redeemed shares', under its corporations statute). Left
  out, the corporation is wound up.
- `SharesAtDeathCalculator.Redemption.date`: The day of the redemption: the day after the corporation's year in
  `corporations` ends, within the estate's first three taxation years.
- `SharesAtDeathCalculator.Redemption.subsection83_2Elected`: Whether the corporation elects s. 83(2) on each class's
  dividend in full (form T2054): its capital part up to the CDA left, the excess a separate non-eligible dividend (s.
  184(3)). Left out, the policy's `redemptionCapitalDividend`.
- `SharesAtDeathCalculator.Redemption.eligibleDividendDesignated`: Where not elected, the part of the taxable dividends
  the corporation designates eligible (s. 89(14)), at most its general rate income pool at the end of its year less the
  eligible dividends it paid in it, their excessive designations excepted (s. 89(1)). Left out, the policy's
  `redemptionEligibleDividend`.
- `SharesAtDeathCalculator.Redemption.affiliatedImmediatelyAfter`: Whether the estate is affiliated with the corporation
  immediately after (s. 251.1(1)(g): a majority-interest beneficiary of the estate, or one affiliated with them,
  controlling it): its loss past the part carried back to the final return is then nil (s. 40(3.6), (3.61)). Required.
- `SharesAtDeathCalculator.OtherHolding.payoutShare`: Their part of what the wind-up pays out after the corporation's
  fixed claims, as a holding's. Mutually exclusive with `shares` and `issuedShares`.
- `SharesAtDeathCalculator.OtherHolding.shares`: Their shares of the residual classes (s. 84(2)), given with
  `issuedShares` in place of `payoutShare`.
- `SharesAtDeathCalculator.OtherHolding.issuedShares`: The total issued shares of those residual classes, given with
  `shares`.
- `SharesAtDeathCalculator.OtherHolding.sharesPaidUpCapital`: Their paid-up capital (s. 84(2)). Left out, the
  corporation's by their part of the payout. Where the corporation's wind-up gives its share classes, left out: its
  wind-up holders' part of each class's paid-up capital by their shares, at the cent, summed (s. 89(1)), is worked from
  them.
- `SharesAtDeathCalculator.OtherHolding.family`: Whether the shares are the deceased's family's (a dependant's, an
  earlier estate's): what the refund kept takes off them or pays them more counts in what a way leaves the heirs.
- `SharesAtDeathCalculator.FixedClaim.shareClassId`: The claim's class among the corporation's wind-up's share classes,
  required where the wind-up gives them: the class's redemption value, paid-up capital and holders are the claim's, so
  `redemptionValue` is left out, and so are each holding's `share` (or `shares` of the `issuedShares`) and
  `sharesPaidUpCapital` of the claim: its holders' shares of the class and their part of its paid-up capital at the cent
  are worked from the wind-up.
- `SharesAtDeathCalculator.FixedClaim.redemptionValue`: The claim's redemption value, which the wind-up pays before the
  rest is shared per share; short of their total, the payout is shared pro rata to them. Only for a wind-up without
  share classes: otherwise the class's (`shareClassId`).
- `SharesAtDeathCalculator.FixedClaimShare.claimId`: The id of the corporation's fixed claim the holding has a part of.
- `SharesAtDeathCalculator.FixedClaimShare.share`: The holding's part of the fixed claim. Mutually exclusive with
  `shares` and `issuedShares`.
- `SharesAtDeathCalculator.FixedClaimShare.shares`: The holder's shares of the fixed claim's class (s. 84(2)), given
  with `issuedShares` in place of `share`.
- `SharesAtDeathCalculator.FixedClaimShare.issuedShares`: The total issued shares of the fixed claim's class, given with
  `shares`.
- `SharesAtDeathCalculator.FixedClaimShare.sharesAdjustedCostBase`: The adjusted cost base of the holding's shares of
  the claim's class, part of the holding's, for the stop-loss rule share by share (s. 112(3.2)). Left out, the holding's
  classes taken together.
- `SharesAtDeathCalculator.FixedClaimShare.capitalDividendsReceived`: Of the holding's `capitalDividendsReceived`, those
  received on its shares of the claim's class, whose loss at death they take off on its own (s. 112(3)(a) works share by
  share) where `sharesAdjustedCostBase` is given; the rest are the residual shares'. Left out, 0.
- `SharesAtDeathCalculator.FixedClaimShare.taxableDividendsReceived`: Of the holding's `taxableDividendsReceived`, those
  received on its shares of the claim's class. Left out, 0.
- `SharesAtDeathCalculator.FixedClaimShare.capitalDividendsReceivedByTheEstate`: Of the holding's
  `capitalDividendsReceivedByTheEstate`, those received on its shares of the claim's class, whose loss on the wind-up
  they take off on its own where `sharesAdjustedCostBase` is given; the rest are the residual shares'. Left out, 0.
- `SharesAtDeathCalculator.FixedClaimShare.taxableDividendsReceivedByTheEstate`: Of the holding's
  `taxableDividendsReceivedByTheEstate`, those received on its shares of the claim's class. Left out, 0.
- `SharesAtDeathCalculator.FixedClaimShare.oldShareCapitalDividendsReceived`: Where the claim's shares were taken in
  exchange for old shares (an estate freeze's frozen shares, s. 86; or under s. 51, 85.1 or 87), of the holding's
  `capitalDividendsReceived`, those received on the old shares, the claim's shares' part of them by their cost of all
  the new shares given for the old ones: they count on the claim's shares too (s. 112(7)(a)), what they take off the
  loss no more than `oldShareAdjustedCostBase` ((7)(b)). Apart from `capitalDividendsReceived`. Left out, 0.
- `SharesAtDeathCalculator.FixedClaimShare.oldShareTaxableDividendsReceived`: Of the holding's
  `taxableDividendsReceived`, those received on the old shares, as `oldShareCapitalDividendsReceived`. Left out, 0.
- `SharesAtDeathCalculator.FixedClaimShare.oldShareAdjustedCostBase`: The old shares' adjusted cost base immediately
  before the exchange, the claim's shares' part of it as of their dividends (s. 112(7)(b)); given with the old shares'
  dividends.
