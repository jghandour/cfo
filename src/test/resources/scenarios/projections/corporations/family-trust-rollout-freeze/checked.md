# A family trust's rollout of a freeze's new shares to a taxpayer

Worked from the law before the engine ran (2026-11-11). estate-freeze-to-trust's plan (Alex freezes HoldCo on January 1,
2027, the family trust subscribing for the 100 new common shares at $100; HoldCo holds a $1,000,000 portfolio earning
10%), with Sam, Alex's spouse (the plan's second taxpayer, born 1970), the trust's only beneficiary in place of Kid, and
a rollout: on March 31, 2027 the trust distributes all its new shares to Sam in satisfaction of Sam's capital interest.
Both die December 31, 2027, the plan's end. ITA s. 107(2), s. 74.4(2), s. 70(5), read in src/test/resources/law/.

## The rollout (s. 107(2))

- A personal trust's distribution: at the trust's cost amount of the new shares immediately before, their $100
  subscription, no gain ((a)); Sam's cost $100 ((b)). s. 107(4.1) doesn't apply: nothing was contributed on s. 75(2)'s
  conditions. The T3s are nil (no income, no gain).

## The corporate attribution rule (s. 74.4(2))

- Sam, Alex's spouse, is a designated person in respect of Alex (s. 74.5(5)(a)(i)) and a specified shareholder of HoldCo
  for the whole period after the January 1 transfer: through the trust to March 30 (s. 248(1) "specified shareholder"
  (e): a discretionary beneficiary owns all its shares), directly from March 31. So Alex's deemed interest is
  estate-freeze-minor-child's for the whole of January 2 to December 31: $1,090,250 x 3% x 364/365 = $32,617.89.

## At the deaths (December 31, 2027)

- Sam holds the 100 new shares at death: deemed disposed of at fair market value (s. 70(5)(a)), the common shares' part
  of HoldCo's wind-up at the last death, $99,275 (estate-freeze's check: $1,189,525, the preferred shares $1,090,250
  first), less the $100 cost the rollout gave: a $99,175 capital gain on Sam's shares. Without the rollout the trust's
  shares are no one's at the death: `familyShares` $99,275 and no gain.
- The shares go under the secondary will ($99,275). How the gain is taxed, the shares at death calculator's choice of
  way out (LOSS_CARRY_BACK, $13,659.47), is that calculator's, checked in its own scenarios; `toHeirs` is the no-rollout
  plan's $928,722.25 less the trust's $99,275 plus Sam's shares less their tax: $915,062.78.

The engine agreed with every figure above. A minor child in Sam's place moves no figure from estate-freeze-to-trust: the
attribution is the same, and a dependant's shares count in the heirs' figures as the trust's did.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Family trust pays HoldCo $100 for the
freeze's new shares, from outside the plan (the trust's own money), on the freeze's day, into its cash and its capital
stock (the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $443,455.59 to $443,459.53; `summary.estates[0].nominal.taxOnShares`
$443,455.59 to $443,459.53; `summary.estates[1].nominal.secondaryWill` $99,275 to $99,375;
`summary.estates[1].nominal.shares` $99,275 to $99,375; `summary.estates[1].nominal.sharesEstateTax` $13,659.47 to
$13,681.09; `summary.estates[1].nominal.sharesGain` $99,175 to $99,275; `summary.estates[1].nominal.taxOnShares`
$13,659.47 to $13,681.09; `summary.milestones[1].nominal.afterTaxEstate` $732,664.36 to $732,738.80; 42 more, nominal
and real, each following from the subscription.
