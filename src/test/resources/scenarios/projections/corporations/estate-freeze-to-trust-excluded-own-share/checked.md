# A freeze's new shares to an excluding trust, the beneficiary holding some of their own

estate-freeze-to-trust-designated-excluded with Kid subscribing 5 of the 100 new common shares directly and the trust
95. Worked from the law before the engine ran (2026-11-11): ITA s. 74.4(2), (4), s. 248(1) "specified shareholder" (e),
read in src/test/resources/law/.

- s. 74.4(4) needs all of (a), (b) and (c). (a): "the only interest that the designated person has in the corporation is
  a beneficial interest in shares of the corporation held by a trust". Kid holds 5 new shares of HoldCo's own, so (a)
  fails and s. 74.4(4) doesn't lift s. 74.4(2), whatever the trust's terms say.
- s. 74.4(2)(a): Kid owns 5 shares directly and, by (e), each of the trust's 95 (a discretionary beneficiary), so 100 of
  the class's 100 for the test: a specified shareholder throughout 2027 (under 18, a designated person).
- So Alex's deemed interest is estate-freeze-to-trust's: $1,090,250 x 3% x 364/365 = $32,617.89, his 2027 return
  estate-freeze-to-trust's (total tax $261,625.75).
- The trust receives nothing; its T3s are nil.

The engine agreed with every figure above.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $99,275.00 (the trust's part of the wind-up payout), toHeirs $933,160.75 up by it; no other figure
moves.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $5 for the freeze's
new shares, from outside the plan (a dependant's own money); Family trust pays HoldCo $95 for the freeze's new shares,
from outside the plan (the trust's own money), on the freeze's day, into its cash and its capital stock (the new shares'
paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $443,455.59 to $443,459.53; `summary.estates[0].nominal.taxOnShares`
$443,455.59 to $443,459.53; `summary.milestones[1].nominal.afterTaxEstate` $651,755.91 to $651,751.97;
`summary.milestones[1].nominal.combined` $1,214,961.50 to $1,215,061.50; `summary.milestones[1].nominal.corporations`
$1,210,000 to $1,210,100; `summary.milestones[1].nominal.familyShares` $99,275 to $99,375;
`summary.milestones[1].nominal.toHeirs` $751,030.91 to $751,126.97; `summary.milestones[1].nominal.total` $1,214,961.50
to $1,215,061.50; 34 more, nominal and real, each following from the subscription.
