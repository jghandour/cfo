# The corporate attribution rule less what a trust pays a minor child

corporate-attribution-child-dividend with Kid's preferred shares held by a family trust (an inter vivos trust created
November 1, 2025, its only beneficiary Kid, discretionary; SHARES, all of it to Kid: EQUAL leaves dependants out), which
receives the $1,000 non-eligible dividend of June 1, 2026 and pays it to Kid the same day. Worked from the law before
the engine ran (2026-11-11): ITA s. 74.4(2)(a), (g), s. 248(1) "specified shareholder" (e), s. 104(19), s. 120.4(1),
read in src/test/resources/law/.

- (a): by (e) Kid owns every share the trust owns, all 10 preferred shares, so a specified shareholder as before; the
  trust's terms don't bar Kid (s. 74.4(4) doesn't apply).
- (g): the $1,000 the trust pays Kid, designated under s. 104(19), is "deemed to be a taxable dividend on the share
  received by" Kid: a taxable dividend Kid received, split income ("split income" (a)(i)), no excluded amount reaching
  it (as in corporate-attribution-child-dividend). So $1,150 comes off: deemed interest $7,479.45 - $2,300 - $1,150 =
  $4,029.45, Alex's 2026 return as there (no tax).
- The trust's 2026 T3: $1,000 received and paid out, deducted (s. 104(6)): no tax. What it pays Kid leaves the plan,
  warned (TRUST_DEPENDANT_ALLOCATION).

The engine agreed with every figure above.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $10.00 (the trust's part of the wind-up payout), toHeirs $86,168.20 up by it; no other figure moves.
