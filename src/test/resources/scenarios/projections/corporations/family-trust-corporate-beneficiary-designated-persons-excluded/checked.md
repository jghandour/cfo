# A corporate beneficiary a designated person owns: no s. 74.4(4) take-out

Worked from the law before the engine ran (2026-12-04): ITA s. 74.4(2), (3), (4), s. 74.5(5), s. 248(1) "specified
shareholder" (e), s. 248(25)(a), s. 104(19), s. 112(1), s. 186, read in src/test/resources/law/. The 2026 figures below;
2027 (both die December 31) repeats the deemed interest and is otherwise the engine's.

Alex and Sam are spouses (born 1976, no income, both dying December 31, 2027). On January 1, 2026 Alex transfers
$400,000 of property to OpCo for 400 preferred shares (redeemable for $400,000): no consideration but shares. Their
family trust (created January 1, 2026; `designatedPersonsExcluded`; EQUAL) holds all 100 of OpCo's common shares; its
beneficiaries are Alex and HoldCo, all of whose 100 common shares Sam holds. OpCo holds $400,000 of cash earning nothing
and carries on no business, so it is no small business corporation (s. 74.4(2)(c)). On July 1 OpCo pays the trust a
$10,000 non-eligible dividend on the common shares.

## Who the trust pays

- The deed bars designated persons from the trust's income and capital. Alex is Sam's spouse, a designated person in
  respect of Sam (s. 74.5(5)(a)), and the plan's deed bars a designated person in respect of any of its taxpayers
  (docs/model/trusts.md): Alex is paid nothing. HoldCo is a corporation, no designated person (s. 74.5(5) names a spouse
  and persons under 18): payable.
- EQUAL among those it may pay: all $10,000 to HoldCo on July 1 (s. 104(24): paid in the year), deducted by the trust
  (s. 104(6)(b)) and designated non-eligible to HoldCo (s. 104(19)). The trust's T3: taxable income nil, no tax.
- HoldCo: a taxable dividend of $10,000 from OpCo on the trust's share (s. 104(19)), deducted on line 320 (s. 112(1));
  OpCo connected through the trust (s. 186(2), s. 251(1)(b), s. 186(4)(a)), so Part IV is HoldCo's part of OpCo's
  dividend refund (s. 186(1)(b)): OpCo has no investment income and no RDTOH, so no refund and Part IV nil. HoldCo's
  taxable income nil; its cash $10,000 from July 1.

## The corporate attribution rule (s. 74.4(2))

- Sam is a designated person in respect of Alex (s. 74.5(5)(a)). Specified shareholder of OpCo, (a) and (d) left out:
  HoldCo, a beneficiary whose share of the trust's income and capital depends on the trustees' discretion, is deemed to
  own each share the trust owns ((e)): all 100 common shares. Sam owns all of HoldCo, so owns those 100 shares
  indirectly ("directly or indirectly"): 100% of the common shares, not less than 10% of a class, throughout 2026.
- s. 74.4(4) can't apply to Sam: (a) asks that "the only interest that the designated person has in the corporation is a
  beneficial interest in shares of the corporation held by a trust"; Sam has no beneficial interest in the trust (s.
  248(25)(a) reaches a right to the trust's income or capital "directly from the particular trust or indirectly through
  one or more trusts or partnerships", not through a corporation), her interest in OpCo being through HoldCo. The deed's
  bar is of persons; HoldCo is paid all the same.
- So the transfer's purpose is taken as met (the projection's convention, docs/model/corporate-attribution.md), Alex is
  resident and OpCo no small business corporation: Alex is deemed to receive interest.
- (d): the outstanding amount is $400,000 (s. 74.4(3)(a): its value less consideration other than excluded
  consideration, the shares being excluded consideration, s. 74.4(1)); the prescribed rate 3% each quarter of 2026
  (`reference/tax/prescribed-rates.json`), for the period after the transfer (s. 74.4(2): "a period after the loan or
  transfer"), January 2 to December 31: $400,000 x 3% x 364/365 = $11,967.12.
- (e): no interest received; (f): no dividends on the preferred shares; (g): Sam received no taxable dividends (HoldCo's
  payout is HoldCo's, no individual's split income, s. 120.4(1)). Deemed interest $11,967.12.
- Alex's 2026 T1: line 12100 $11,967.12, his only income. Federal tax nil (the basic personal amount exceeds it);
  Ontario tax nil (its basic personal amount); no Ontario Health Premium (taxable income under $20,000). Sam: no income.

Without increment 8's change the engine read no corporate beneficiary in the specified-shareholder test (Sam owning
nothing of OpCo) and Alex had no deemed interest.

The engine agreed with every figure above but one: worked first as $12,000 (365 days), the deemed interest is
$11,967.12, the period being after the transfer's day (the projection's reading, as estate-freeze-to-trust's 364/365 for
a freeze on January 1); corrected from the statute's words after the engine ran.

2026-12-04, the batch 6 merge: HoldCo's `dividendsReceived` now holds the non-eligible dividends the trust designated to
it (B58, increment 7: a `FromTrust` flow's income among its dividends received, as its Schedule 3 has them), and the
trust's slip to HoldCo has no gross-up or credit boxes (box 18 a corporation, increment 7: those are an individual's);
`engine.tables` lists `CAPITAL_PROPERTY_RULES` in place of `ESTATE_RULES` (the stop-loss rule's (a)(iii) half,
`tax/capital/federal.json`). Re-recorded; no other figure moved.
