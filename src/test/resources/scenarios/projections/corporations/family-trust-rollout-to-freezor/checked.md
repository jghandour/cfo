# A family trust's rollout of growth shares to a freezor after the freeze

Worked from the law before the engine ran (2026-11-11). family-trust-rollout-freeze's HoldCo ($1,000,000 portfolio
earning 10%, 100 common shares, $100 of paid-up capital), held half by Alex (50 common, $50 cost) and half by the family
trust (50 common, $50 cost), Alex the trust's only beneficiary. Alex freezes HoldCo on January 1, 2027, the trust
subscribing for 100 new common shares at $100; on March 31, 2027 the trust distributes half of everything it holds of
HoldCo to Alex. Alex dies December 31, 2027, the plan's end. ITA s. 86, 107(2), 70(5), read in src/test/resources/law/.

## The freeze (January 1, 2027)

- Alex is the freezor: the only taxpayer holding growth shares that day (the rollout is later). Alex's 50 common are
  exchanged for preferred shares (s. 86) worth what those 50 would get on a wind-up at the end of 2026: HoldCo pays out
  $1,090,250 then (estate-freeze's check), half to Alex's 50 of the 100 shares: $545,125. The trust's 50 common aren't
  frozen (the trust is no freezor).

## The rollout (March 31, 2027; s. 107(2))

- No property was contributed on s. 75(2)'s conditions, so s. 107(4.1) doesn't apply: half the trust's property, 25 old
  common and 50 new, go to Alex at the trust's cost amount, $25 + $50 = $75, no gain ((a)); Alex's cost $75 ((b)). The
  trust keeps 25 old common and 50 new at $75. The T3s are nil.
- Alex now holds 50 frozen shares (the preferred, by number the 50 they froze) and 75 growth shares received after the
  freeze, which share HoldCo's growth with the trust's 75, one share as much as another. Before this change the engine
  took all of Alex's growth shares as frozen (and refused the rollout).

## At the death (December 31, 2027)

- HoldCo pays out $1,189,525 on the wind-up (estate-freeze's check): the preferred $545,125 first, the rest $644,400
  shared by the 150 common, $4,296 each: Alex's 75 $322,200, the trust's 75 $322,200.
- Alex's deemed proceeds (s. 70(5)(a)): $545,125 + $322,200 = $867,325, at a cost of $50 (the preferred take the frozen
  common's cost) + $75 = $125: a capital gain of $867,200. The trust's shares stay the trust's, counted in the heirs'
  figures as the family's: $322,200.
- How the gain is taxed (the shares at death calculator's way out) is that calculator's, checked in its own scenarios.

The engine agreed with every figure above once fixed: it first gave Alex's received shares a cost of $62.50, sharing the
trust's $75 cost amount among the received old common by their part's cost ($25 of the trust's entered $150, not the
whole holding's $50), so $12.50 for them where it is $25 (Shareholders: a part of a holding weighs as the whole).

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Family trust pays HoldCo $100 for the
freeze's new shares, from outside the plan (the trust's own money), on the freeze's day, into its cash and its capital
stock (the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.secondaryWill` $867,325 to $867,375.01; `summary.estates[0].nominal.shares` $867,325 to
$867,375.01; `summary.estates[0].nominal.sharesEstateTax` $344,078.11 to $344,103.54;
`summary.estates[0].nominal.sharesGain` $867,200 to $867,250.01; `summary.estates[0].nominal.sharesWay`
"LOSS_CARRY_BACK" to "FIFTY_PERCENT_SOLUTION"; `summary.estates[0].nominal.taxOnShares` $344,078.11 to $344,103.54;
`summary.milestones[1].nominal.afterTaxEstate` $523,658.39 to $523,682.97; `summary.milestones[1].nominal.combined`
$1,210,411.50 to $1,210,511.50; 42 more, nominal and real, each following from the subscription.

2026-12-07: the line 100 convention (docs/model/shares-at-death.md, Conventions, 50% solution capital dividend: the
owner's decision of 2026-12-07) elects the 50% solution's statutory breakpoint, the best of them by the heirs' amount,
which leaves the heirs no more than the loss carry-back; tied, the way taken is the one with the fewer elections
(docs/model/conventions.md, Ties between elections): `sharesWay` FIFTY_PERCENT_SOLUTION → LOSS_CARRY_BACK,
`sharesEstateTax` and `taxOnShares` $344,103.54 → $344,103.55, `afterTaxEstate` $523,682.97 → $523,682.96, `toHeirs`
$845,932.96 → $845,932.95, a cent less, within the band (at least $0.63 on any request).
