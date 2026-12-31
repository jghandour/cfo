# A freeze's new shares: a minor's own 5% and 5% through a trust make a specified shareholder

estate-freeze-to-trust with the 100 new common shares subscribed 5 by Kid, 5 by the family trust (Kid its only
beneficiary, discretionary, no exclusion) and 90 by Robin (a dependant born 2000, 27 in 2027: not a designated person).
Worked from the law before the engine ran (2026-11-11): ITA s. 74.4(2)(a), s. 248(1) "specified shareholder" (e), s.
74.5(5), read in src/test/resources/law/.

- A specified shareholder "owns, directly or indirectly, ... not less than 10% of the issued shares of any class"; (e)
  deems a discretionary beneficiary to own each share the trust owns. Kid owns 5 directly and 5 through the trust: 10 of
  100, 10%, so a specified shareholder, though neither holding alone is.
- Kid is a designated person in respect of Alex all 2027 (under 18), so s. 74.4(2) deems Alex the interest of
  estate-freeze-to-trust: $1,090,250 x 3% x 364/365 = $32,617.89, his 2027 return estate-freeze-to-trust's (total tax
  $261,625.75). None of the new shares are Alex's at his death, as there.
- Robin isn't a designated person (18 or over), so his 90 shares don't reach the test.
- The trust receives nothing; its T3s are nil.

The engine agreed with every figure above.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $99,275.00 (the trust's part of the wind-up payout), toHeirs $933,160.75 up by it; no other figure
moves.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $5 for the freeze's
new shares, from outside the plan (a dependant's own money); Family trust pays HoldCo $5 for the freeze's new shares,
from outside the plan (the trust's own money); Robin pays HoldCo $90 for the freeze's new shares, from outside the plan
(a dependant's own money), on the freeze's day, into its cash and its capital stock (the new shares' paid-up capital),
not its retained earnings. What follows from it moves with it: `summary.estates[0].nominal.sharesEstateTax` $443,455.59
to $443,459.53; `summary.estates[0].nominal.taxOnShares` $443,455.59 to $443,459.53;
`summary.milestones[1].nominal.afterTaxEstate` $651,755.91 to $651,751.97; `summary.milestones[1].nominal.combined`
$1,214,961.50 to $1,215,061.50; `summary.milestones[1].nominal.corporations` $1,210,000 to $1,210,100;
`summary.milestones[1].nominal.familyShares` $99,275 to $99,375; `summary.milestones[1].nominal.toHeirs` $751,030.91 to
$751,126.97; `summary.milestones[1].nominal.total` $1,214,961.50 to $1,215,061.50; 34 more, nominal and real, each
following from the subscription.
