# An estate freeze's new shares to a family trust whose beneficiary is a minor child

estate-freeze-minor-child with the new common shares subscribed by the family trust (an inter vivos trust created June
1, 2026, its only beneficiary Kid, born 2015, discretionary) instead of Kid. Worked from the law by comparison with
estate-freeze-minor-child after the engine ran (2026-11-11): ITA s. 74.4(2), (4), s. 248(1) "specified shareholder" (e),
read in src/test/resources/law/.

- The freeze on January 1, 2027 is Alex's transfer of his common shares to HoldCo. s. 74.4(2)(a) asks whether Kid, a
  designated person in respect of Alex (under 18, s. 74.5(5)(a)(ii)), would be a specified shareholder of HoldCo read
  without (a) and (d) of the definition; its (e) deems a beneficiary whose share of the trust's income or capital
  depends on a discretion to own each share the trust owns, so Kid owns all of the new common shares for the test: 10%
  or more of the class. The benefit through a trust is expressly reached ("directly or indirectly, by means of a
  trust"). s. 74.4(4) doesn't lift it: the trust's terms don't bar Kid from its income and capital (its
  designatedPersonsExcluded is left out).
- So the deemed interest is estate-freeze-minor-child's: $1,090,250 x 3% x 364/365 = $32,617.89, Alex's 2027 return the
  same ($577,692.89, total tax $261,625.75).
- The trust receives nothing (the new shares are paid no dividends in the plan): its T3s are nil, its cash nil.
- Unlike Kid's own new shares, the trust's aren't the family's at Alex's death (familyShares nil, toHeirs $99,275 less):
  the trust at the last death is the design's slice 9.

The engine agreed with every figure above.

Reworked from the law 2026-11-11 (an independent review of slice 5), not from the engine: s. 74.4(2)(a) with s. 248(1)
"specified shareholder" (e) gives Kid all 100 new shares, 10% or more of the class; s. 74.4(4) needs (b), which the
trust's terms (no designatedPersonsExcluded) fail; (d) $1,090,250 x 3% = $32,707.50, x 364/365 (January 2 to December
31, the period after the January 1 transfer) = $32,617.89; (e), (f) and (g) nil (no interest, no dividends on the new
shares or to Kid). The rest of Alex's 2027 return is estate-freeze-minor-child's, hand-checked there, the deemed
interest its only line here that the trust could move. Every figure above agrees.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $99,275.00 (the trust's part of the wind-up payout), toHeirs $933,160.75 up by it; no other figure
moves.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Family trust pays HoldCo $100 for the
freeze's new shares, from outside the plan (the trust's own money), on the freeze's day, into its cash and its capital
stock (the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $443,455.59 to $443,459.53; `summary.estates[0].nominal.taxOnShares`
$443,455.59 to $443,459.53; `summary.milestones[1].nominal.afterTaxEstate` $651,755.91 to $651,751.97;
`summary.milestones[1].nominal.combined` $1,214,961.50 to $1,215,061.50; `summary.milestones[1].nominal.corporations`
$1,210,000 to $1,210,100; `summary.milestones[1].nominal.familyShares` $99,275 to $99,375;
`summary.milestones[1].nominal.toHeirs` $751,030.91 to $751,126.97; `summary.milestones[1].nominal.total` $1,214,961.50
to $1,215,061.50; 34 more, nominal and real, each following from the subscription.
