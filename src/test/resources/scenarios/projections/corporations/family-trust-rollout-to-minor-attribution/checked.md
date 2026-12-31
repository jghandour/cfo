# A family trust's rollout to a minor child, then the corporate attribution rule and TOSI

corporate-attribution-child-through-trust with a rollout: on May 1, 2026 the family trust distributes all its HoldCo
preferred shares (10, the whole class) to Kid (17, a dependant, born July 1, 2008), its only beneficiary, with a capital
interest, in satisfaction of it, so Kid holds them when HoldCo pays its $1,000 non-eligible dividend on June 1, 2026.
Worked from the law before the engine ran (2026-11-11): ITA s. 107(2), s. 74.4(2)(a), (g), (4), s. 248(1) "specified
shareholder", s. 120.4(1), read in src/test/resources/law/.

- The rollout: a personal trust's, at its cost amount, no gain (s. 107(2)(a); nothing contributed on s. 75(2)'s
  conditions, so s. 107(4.1) doesn't apply). The trust's 2026 T3: nothing received, nil.
- (a): Kid is a specified shareholder throughout the transfer's period (April 1 to June 30, 2026, the day before Kid
  turns 18): until May 1 owning the trust's 10 preferred shares by "specified shareholder" (e) (the trust's terms don't
  bar Kid, s. 74.4(4)), from May 1 owning them directly, all the issued shares of the class. The deemed interest is as
  before, (d) $1,000,000 x 3% x 91/365 = $7,479.45.
- (g): the June 1 dividend is a taxable dividend Kid received directly on the shares: split income ("split income"
  (a)(i); Kid is under 18, no excluded amount reaches it), $1,150 grossed up. Deemed interest $7,479.45 - $2,300 -
  $1,150 = $4,029.45, Alex's 2026 return as there (income $6,329.45, no tax).
- TOSI: Kid's dividend is split income; Kid is a dependant, taxed outside the plan: it leaves the plan, warned as a
  dependant's dividend (DEPENDANT_DIVIDENDS), not as a trust's allocation.

The engine agreed with every figure above: only the trust's T3 (nothing received) and the warning differ from
corporate-attribution-child-through-trust.

2026-11-14, the year's capital gains (Schedule 6) exact, no longer rounded to the cent (docs/model/corporate-tax.md,
Rounding: the taxable capital gains carry no rounding), so the corporation's gains, its CDA and what follows from them
(the shares' tax or value at the death) move by at most $0.01. Re-recorded, not worked again.
