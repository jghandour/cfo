# A rollout lost to s. 75(2) on an account's holdings (s. 107(4.1)(b))

Worked from the law before the engine ran (2026-11-11). family-trust-rollout-fair-market-value's plan (the trust,
created June 30, 2006, holds all 100 of OpCo's common shares, cost $100, OpCo $60,000 of cash, and distributes them all
to Sam on March 31, 2027, before its 21-year day, June 30, 2027), but with no gift: instead Alex, a capital beneficiary
with Sam (26, an adult dependant), transfers a $10,000 non-registered account (cost $10,000, no return) to the trust on
January 1, 2026.

## The transfer (2026)

- s. 69(1)(b)(ii): a gift to a family trust, Alex deemed to receive its fair market value, $10,000, its cost $10,000: no
  gain. s. 69(1)(c): the trust's cost $10,000.
- s. 75(2)(a)(i): the trust holds the account's holdings on condition that they may revert to Alex, a capital
  beneficiary; they earn nothing, so nothing is attributed. 2026's T3: nothing.

## The distribution (March 31, 2027)

- s. 107(4.1): (a) in satisfaction of Sam's capital interest; (b) s. 75(2) was applicable at a particular time (from
  January 1, 2026) "in respect of any property of the particular trust": the account's holdings. Not the shares
  distributed, but (b) asks of any property, so the shares go at fair market value. (c) Sam is neither Alex, from whom
  the trust received the property, nor Alex's spouse (s. 73(1)); (d) Alex is alive (dies December 31, 2027). So s.
  107(2.1) applies, not s. 107(2).
- s. 107(2.1)(a): deemed disposed of at fair market value, valued as the base scenario's (OpCo wound up the day after
  December 31, 2026: $60,000). Gain $60,000 - $100 = $59,900.00, taxable $29,950.00. The shares aren't the account's
  property, so s. 75(2) doesn't make the gain Alex's: the trust's, kept (no cash comes with it).
- s. 104(4)(b) at the end of June 30, 2027: the shares are gone; the investments, $10,000 at a $10,000 cost: no gain.

## 2027 T3

As the base scenario's: a $59,900 gain kept, net and taxable income $29,950.00; federal $12,279.50 (the minimum tax over
the $9,883.50 regular), Ontario $7,069.50; total $19,349.00, due March 30, 2028 (after the plan).
- TRUST_ROLLOUT_AT_FAIR_MARKET_VALUE: $19,349.00. Before the fix the distribution was at cost (s. 107(2)): no gain, the
  T3 nil.

## At Alex's death (December 31, 2027)

- The trust's investments ($10,000) and Sam's shares ($60,000) count in the heirs' figures as the family's, less the T3
  tax still owed: `familyShares` $60,000 + $10,000 - $19,349 = $50,651.00.
