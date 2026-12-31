# Excluded shares (c) of a corporation receiving a business's dividends through a trust

Worked from the law before the engine ran (2026-12-04): ITA s. 120.4(1) "excluded shares", "excluded amount", "related
business", "split income", s. 120.4(2), (3), s. 104(19), read in src/test/resources/law/. The 2026 figures below; 2027
(both die December 31) is the engine's.

Alex (46 in 2026) and Sam (41) are spouses. OpCo carries on a business ($100,000 of business income); Alex holds its 50
common shares and the family trust (created January 1, 2026, its one beneficiary HoldCo) its 50 trust-common shares. Sam
holds all of HoldCo's shares; HoldCo carries on no business, less than 90% of its income is from services and it is no
professional corporation (`excludedSharesFacts`). On July 1 OpCo pays the trust a $20,000 non-eligible dividend on the
trust-common shares, which the trust pays HoldCo that day (s. 104(19): a taxable dividend on the trust's share of OpCo).
On December 15 HoldCo pays Sam a $10,000 non-eligible dividend ($11,500 taxable). Neither works in either business.

- Related business: OpCo's business is one in respect of Sam ("related business" (c)(i)(B)? no: (b) and (c) aside, Alex,
  a source individual related to Sam, owns 50 of OpCo's 100 shares, 10% or more of its value, (c)(i)(A) of the source
  individual): a related business in respect of Sam.
- Excluded shares (c): "all or substantially all of the income of the corporation for the last taxation year ... is
  income that is not derived, directly or indirectly, from one or more related businesses in respect of the specified
  individual other than a business of the corporation". HoldCo's income is the dividend OpCo's business pays it through
  the trust (s. 104(19) deems it a taxable dividend on the trust's OpCo share, received by HoldCo): derived indirectly
  from OpCo's business, a related business, not HoldCo's own. (c) fails: Sam's HoldCo shares aren't excluded shares, so
  the dividend isn't an excluded amount under (g)(i). Not (e)(i) either (derived from a related business), nor (e)(ii)
  (Sam doesn't work in it), nor s. 120.4(1.1)(c) (Alex hasn't attained 64). No reasonable return is given.
- So the $11,500 is Sam's split income ((a)(i): a taxable dividend on a private corporation's shares), taxed at the top
  rates less only the dividend tax credits (s. 120.4(2), (3)): federal 33% x $11,500 = $3,795 less $1,038.46, $2,756.54;
  Ontario at its top rate with its surtax (20.53%, as tosi-hours-worked has it) $2,360.95 less $343.42, $2,017.53;
  $4,774.06 (tosi-excluded-shares-death-year's figure for the same $11,500), with a TOSI warning.
- Before increment 8 the engine read HoldCo's income as its own ((c) met, holding no corporation directly): excluded
  shares, the dividend an excluded amount, no split income.
- HoldCo: $20,000 on Schedule 3 from OpCo, designated by the trust, deducted on line 320 (s. 112(1)); OpCo, carrying on
  an active business, has no refundable tax, so Part IV (connected or not) is nil.

The engine agreed with every figure above but one: Ontario's tax on the split income was first worked at 13.16% with no
surtax ($3,926.52 in all); its rate with the surtax, as the hand checks cited have it, gives $4,774.06, corrected after
the engine ran.

2026-12-04, the batch 6 merge: HoldCo's `dividendsReceived` now holds the non-eligible dividends the trust designated to
it (B58, increment 7), and the trust's slip to HoldCo has no gross-up or credit boxes (box 18 a corporation, increment
7); `engine.tables` lists `CAPITAL_PROPERTY_RULES` in place of `ESTATE_RULES` (the stop-loss rule's (a)(iii) half,
`tax/capital/federal.json`). Re-recorded; no other figure moved.
