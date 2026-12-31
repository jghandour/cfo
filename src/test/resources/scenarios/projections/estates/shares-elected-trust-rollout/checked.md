# An election at a first death on shares a trust's rollout gave the deceased

Checked when made (2026-12-07), from the law, before the engine ran: the shares' figures; the returns' tax is the
personal tax calculator's (its model checks it), the trust's T3 the trust calculator's.

HoldCo holds $100,000 of cash, earning nothing, and pays no dividends; its one class, common, has 200 shares: Alex holds
100 at a cost of $1,000, and the family trust (created June 30, 2006, Alex and Sam its beneficiaries) the other 100 at
$100, bought with a gift from someone outside the plan (a grandparent) on terms that let the grandparent decide who
receives it (`contributorDetermines`). On March 31, 2027 the trust distributes all its HoldCo shares to Alex. Alex dies
on December 31, 2027 electing 50 of his common shares out of the spousal rollover (s. 70(6.2)); Sam, resident, takes
them by the will and dies on December 31, 2029. Ontario.

## The rollout (s. 107(2.1), (4.1))

- s. 107(4.1): the distribution is in satisfaction of Alex's capital interest ((a)); s. 75(2) applied to the trust's
  property (the gift, then the shares substituted for it, s. 248(5)), never since disposed of at fair market value
  ((b)); Alex is neither the grandparent nor their spouse ((c)). So s. 107(2.1) applies and s. 107(2) doesn't.
- s. 107(2.1)(a), (b): the trust disposes of the shares at their fair market value, and Alex acquires them at it. Valued
  as the plan values a rollout at value (family-trust-rollout-fair-market-value), HoldCo wound up the day after the year
  end before (December 31, 2026): its $100,000 to its 200 common shares, $500 a share; the trust's 100, $50,000. Alex's
  cost of them: $50,000, not the $100 the trust entered (the engine's figure before F15, found building the s. 70(6.2)
  election).

## Alex's death, December 31, 2027

- HoldCo still holds $100,000, its shares worth $500 each (the route-free wind-up pays its one class all of it: no
  paid-up capital, no gain, no tax).
- Alex's common shares are one pool (s. 47(1)): 200 shares, cost $1,000 + $50,000 = $51,000, $255 a share. The 50
  elected (at most his 100 entered, so the 50 filed) are deemed sold for 50 × $500 = $25,000 (s. 70(5)(a)), their cost
  50 × $255 = $12,750: a $12,250 gain on Alex's 2027 final return (Schedule 3, line 13200; $6,125 taxable), its tax paid
  from the household's cash with the year's balance. With the trust's cost as entered the pool would cost $1,100 and the
  gain be $25,000 − $275 = $24,725.
- The other 150 roll to Sam at Alex's cost, 150 × $255 = $38,250 (s. 70(6)(d)(ii)).
- Sam's cost of the 200 shares from 2028 (`recipientCost`): $25,000 + $38,250 = $63,250 (s. 70(5)(b), 70(6)(d)).
- `summary.estates[0].sharesGain`: $12,250 (the first death's gain on its final return).

## Sam's death, December 31, 2029

- HoldCo still holds $100,000; Sam's 200 shares, cost $63,250, are deemed sold for it (s. 70(5)(a)): a $36,750 gain on
  her final return before the estate's way.

- Alex's capital interest (s. 107(2.1)(c)): the part the distribution satisfies is disposed of for $50,000 less the
  trust's $49,900 gain, $100 (no eligible offset, s. 108(1)). For a gain its cost is at least its cost amount, the
  trust's $100 cost amount of the shares (s. 107(1)(a); s. 108(1) "cost amount" (a)): none; for a loss its cost is nil
  (s. 107(1.1)(b)): none. Nothing on Alex's 2027 return for it (docs/model/estate-tax.md, Readings).

Not checked here: the way the estate takes at Sam's death, read from the engine.

Read after the engine ran: every figure above as worked (lines 13200 of Alex's 2027 and Sam's 2029 final returns,
$12,250 and $36,750; the estates' rows' sharesGain the same). Sam's estate takes the double tax way; her final return's
tax on the gain is nil, its $18,375 taxable part under her basic personal and age amounts, as Alex's $6,125 is under
his.
