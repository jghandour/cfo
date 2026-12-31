# A rollout at fair market value whose gain s. 75(2) makes the contributor's

Worked from the law before the engine ran (2026-11-11). family-trust-rollout-fair-market-value's plan (the trust,
created June 30, 2006, distributes all 100 of OpCo's common shares, cost $100, to Sam on March 31, 2027; a $100 gift on
June 30, 2006 bought them, on terms that let its contributor decide who receives it, `contributorDetermines`), but the
gift is Alex's, a taxpayer in the plan (resident in Canada, alive through 2027), not a grandparent's.

## The distribution

- s. 107(4.1) as there: s. 75(2) applied to the trust's property (the gift, the shares substituted for it, s. 248(5);
  (a)(ii)), Sam is neither Alex nor Alex's spouse ((c)), Alex exists ((d)). s. 107(2.1)(a): disposed of at fair market
  value, $60,000 (OpCo wound up on December 31, 2026: its $60,000 of cash), a $59,900.00 gain, its taxable capital gain
  $29,950.00 (s. 38(a)).
- s. 75(2): "any taxable capital gain ... from the disposition of the property or of property substituted for the
  property" is, while Alex exists and is resident in Canada, deemed Alex's. All the trust's OpCo shares came from Alex's
  gift (the only contribution), so all of it: a $59,900.00 capital gain on Alex's 2027 return (March 31, 2027), taxable
  capital gain $29,950.00 (T1 line 12700, Schedule 3). It isn't the trust's: its T3 has no gain.

## 2027 T3

- Nothing: no income, no gain, no tax. TRUST_ROLLOUT_AT_FAIR_MARKET_VALUE still says the distribution is at fair market
  value; the tax it adds to the trust's T3 is nil.

## Alex's 2027 return (the final return, Alex dying December 31, 2027)

- Taxable capital gains (line 12700) $29,950.00, Alex's only income: net and taxable income $29,950.00.
- Its tax, worked after the engine ran (the calculator's, checked by its own comparisons): federal 14% x $29,950 =
  $4,193.00, under the basic personal amount's and the eligible dependant amount's credits for Sam (14% x $16,452 each,
  $4,606.56): nil. Ontario 5.05% x $29,950 = $1,512.475 less the same two credits (5.05% x ($12,989 + $11,029) =
  $1,212.909) $299.566, which the tax reduction (2 x ($300 + $554 for Sam) = $1,708, over it) takes to nil. The Ontario
  Health Premium: 6% of the $9,950 over $20,000, capped at $300: $300.00. Total tax $300.00.

## At Alex's death

- Sam's shares count in the heirs' figures as the family's: `familyShares` $60,000.00 (the trust owes no T3 tax now);
  `toHeirs` is family-trust-rollout's $65,261.50 less Alex's $300.00: $64,961.50.

The engine agreed with every figure above.
