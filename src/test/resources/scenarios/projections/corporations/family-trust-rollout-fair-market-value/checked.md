# A family trust's rollout lost to s. 75(2) (s. 107(4.1))

Worked from the law before the engine ran (2026-11-11). family-trust-rollout's plan (the trust distributes all 100 of
OpCo's common shares, cost $100, to Sam on March 31, 2027, before its 21-year day, June 30, 2027), but the trust's
property includes a gift of $100 on June 30, 2006 by someone outside the plan (a grandparent), which bought the shares,
on terms that let the grandparent decide who receives it (`contributorDetermines`): property held on s. 75(2)(a)(ii)'s
condition, the shares substituted for it (s. 248(5)).

## The distribution

- s. 107(4.1): (a) the distribution is in satisfaction of Sam's capital interest; (b) s. 75(2) was applicable to
  property of the trust (the gift, then the shares; read without "while the person is resident in Canada"), and the
  shares were never disposed of at fair market value since (the trust's first 21-year day is June 30, 2027, after the
  distribution); (c) Sam is neither the grandparent, from whom the trust received the property, nor their spouse (s.
  73(1)); (d) the grandparent is taken as living (a contributor outside the plan; docs/model/trusts.md, Conventions). So
  s. 107(2.1) applies, not s. 107(2).
- s. 107(2.1)(a): the trust is deemed to dispose of the shares for their fair market value then. Valued as the 21-year
  disposition and the freezes are, OpCo wound up the day after the year end before (December 31, 2026): its $60,000 of
  cash, no income and no tax, all to the common shares: $60,000. (b) Sam acquires them at $60,000.
- Capital gain (s. 39(1)(a), s. 40(1)(a)(i)) $60,000 - $100 = $59,900.00; taxable capital gain (s. 38(a), 1/2)
  $29,950.00. Nothing is paid out (no cash comes with it), so s. 104(6) deducts nothing: kept. s. 75(2) would make the
  gain the grandparent's while they're resident in Canada; the plan has no return for someone outside it and keeps what
  their property earns the trust's, as it keeps their gift's dividends (docs/model/trusts.md).
- s. 104(4)(b) at the end of June 30, 2027: the trust holds nothing, no gain.

## 2027 T3

The same T3 as family-trust-21-year-disposition's (a $59,900 gain kept, nothing else): net and taxable income
$29,950.00; federal tax 33% $9,883.50, the minimum tax $12,279.50 (adjusted taxable income $59,900, 20.5%) over it:
federal $12,279.50; Ontario $6,148.735 + s. 19.2(3.1)'s additional tax $920.7653 = $7,069.50; total $19,349.00, due
March 30, 2028.
- TRUST_ROLLOUT_AT_FAIR_MARKET_VALUE: the tax the gain adds, $19,349.00. No TRUST_21_YEAR_DISPOSITION.

## 2026 T3

- Nothing.

## At Alex's death (December 31, 2027)

- Sam's shares count in the heirs' figures as the family's: `familyShares` $60,000, as in family-trust-rollout.

## 2026-11-11: the trust's cash and investments in the heirs' figures

At the end of the plan the heirs' figures count what the trust holds for the family, untaxed at the death as its shares
are: its cash $0.00 and investments $0.00 at the last year's end, less the T3 tax it still owes, $19,349.00
(docs/model/trusts.md). familyShares $60,000.00 to $40,651.00, toHeirs $65,261.50 to $45,912.50 (real the same, the
plan's inflation nil). No other figure moved.

## 2026-11-11: s. 75(2) on the gain

A gain s. 75(2) makes a plan contributor's is now on their return (family-trust-rollout-contributor-gain); this one's
contributor is outside the plan, so it stays the trust's. TRUST_ROLLOUT_AT_FAIR_MARKET_VALUE's message says so; no
figure moved.
