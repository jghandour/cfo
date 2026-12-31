# A family trust pays a corporate beneficiary a dividend past its share of the payer's safe income

HoldCo's safe income was worked before the engine ran (the previous slice's hand check; docs/model/corporations.md, Safe
income on hand); the rest after it ran, each figure from ITA s. 55(2), (2.1), (5)(f), 104(19), 112(1), 123 to 125,
129(1)(a), 186(1)(b), 186(4)(a) and Ontario's Taxation Act, 2007, src/test/resources/law/, and
docs/model/corporate-tax.md's readings of s. 55(2).

As `family-trust-corporate-beneficiary`, with OpCo's `openingSafeIncome` $20,000: the family trust holds all of OpCo's
shares; OpCo starts 2026 with a $30,667 NERDTOH, earns nothing and pays the trust a $90,000 non-eligible dividend on
June 30, paid out that day EQUAL to Alex and HoldCo, all of whose shares Alex holds.

- HoldCo's safe income: s. 104(19) deems its $45,000 "a taxable dividend on the share received by" it, the trust's
  shares; the income that could reasonably be considered to contribute to the gain on those shares immediately before
  the dividend is OpCo's $20,000 (s. 55(2.1)(c)), behind the whole $90,000 paid on them that day. Shared by the
  dividends paid on the shares, as the projection shares it among holders (docs/model/corporations.md, Safe income on
  hand): $20,000 × $45,000 ÷ $90,000 = $10,000. The excess, $35,000.
- The part of the excess s. 55(2) deems not a dividend: the portion subject to Part IV and not refunded in the series
  stays a dividend (docs/model/corporate-tax.md: shared pro rata between (5)(f)'s two dividends; no refund in the
  series). The Part IV in respect of the dividend: OpCo's refund $30,667 (the lesser of its NERDTOH and 38 1/3% of
  $90,000, s. 129(1)(a)) × $45,000 ÷ $90,000 = $15,333.50 (s. 186(1)(b)); the portion it falls on, $15,333.50 ÷ 38 1/3%
  = $40,000.43. The gain: $35,000 × (1 − $40,000.43 ÷ $45,000) = $3,888.55 (`safeIncomeCapitalGain`), Schedule 6 $3,889
  and a $1,945 taxable capital gain in whole dollars; the other half $1,944.28 into the CDA.
- What stays a dividend: $45,000 − $3,888.55 = $41,111.45, line 320 $41,111 (s. 112(1)); connected through the trust (s.
  186(2), (4)(a), as in `family-trust-corporate-beneficiary`), Part IV its share of OpCo's refund on it: $30,667 ×
  $41,111 ÷ $90,000 = $14,008 (s. 186(1)(b)).
- Part I: net income $43,056 ($41,111 + $1,945), taxable income $1,945, all aggregate investment income (no business, so
  no small business deduction): federal 38% $739, less the 10% abatement $195, plus the refundable 10 2/3% on $1,944
  (adjusted, s. 123.3) $207: $751; Ontario 11.5% $224. Total tax $14,983 with Part IV.
- NERDTOH at the year's end: Part IV on connected dividends $14,008 plus 30 2/3% of $1,944, $596: $14,604.
- HoldCo's cash $45,000, its tax owing $14,983, net assets $30,017. The household's corporate tax a $15,684 refund
  (OpCo's $30,667 refund less HoldCo's $14,983), $351 more refunded than `family-trust-corporate-beneficiary`'s;
  HoldCo's shares at Alex's death $44,621 (its net assets with its NERDTOH), $379 less.

The engine agreed with every figure above. B63's "$41,111.11 of safe income" was line 320's $41,111 read as the safe
income: the engine gives HoldCo's row the $10,000 the hand check did.

2026-12-04, the batch 6 merge: HoldCo's Schedule 1: the s. 55(2) gain on the dividend the trust designated stays in
amount A and comes off on line 396 (`otherDeductions`, "certain items included in income that are not taxable"), no
longer line 401's gain on disposal: the financial statements never have the deemed gain (b6-shoulds). The tax is the
same; `engine.tables` lists `CAPITAL_PROPERTY_RULES` in place of `ESTATE_RULES` (the stop-loss rule's (a)(iii) half,
`tax/capital/federal.json`). Re-recorded; no other figure moved.
