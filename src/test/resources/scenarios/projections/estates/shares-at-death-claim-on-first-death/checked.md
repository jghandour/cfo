Checked by hand when added (2026-11-11), worked from the request before the engine ran:

property/life-insurance-corporate-claim-paid-next-year with Sam dying a year sooner, at the end of 2027 (life expectancy
61): the claim on Alex's death (December 31, 2026) is paid to HoldCo on January 30, 2027, in the year of Sam's death,
before it.

- Alex's shares pass to Sam at their cost (s. 70(6)): nil, Alex's holding giving no cost base; nothing is valued at his
  death.
- 2026 and 2027 as in that scenario: HoldCo's 2027 closing holds the $100,000 portfolio and the $500,000 of proceeds
  less the 2026 premium of $1,200, $598,800 of net assets, and its CDA the $490,000 credit ($500,000 − $10,000, s. 89(1)
  "capital dividend account" (d)). Every return is nil.
- At Sam's death the shares are deemed disposed of at their fair market value immediately before it (s. 70(5)(a)).
  HoldCo had received the proceeds by then: cash, no longer a policy. s. 70(5.3) values a life insurance policy on the
  individual who died (or one not dealing at arm's length with them) at its cash surrender value immediately before the
  death; HoldCo held none at Sam's death, the policy on Alex having paid its claim, so nothing comes out of HoldCo's
  value: the wind-up the day after pays $598,800, the shares' value at death is $598,800 (`shares`), all under the
  secondary will, and the gain on Sam's final return $598,800 − nil = $598,800 (`sharesGain`). The figures of the
  scenario where Sam dies in 2028.
- Before the fix the engine took all the year's proceeds and their CDA credit out of the value before the death, as
  though paid at Sam's: the value at death $98,800, the gain $98,800 (`shares` still the payout), and the pipeline's
  $500,000 beyond its note paid as capital dividends (its way taken).

The tax on the shares (the final return's and the estate's, and the way they choose) is the personal tax and T3
calculators', checked on their own; run after, the response's taxes are theirs on the figures above.
