# A gift a loss carried back leaves unclaimed, carried on

tax/loss-carry-back with a $500 gift on June 1, 2026 and a second fund realizing a $40,000 gain in 2028.

Worked from the law before the engine ran (2026-11-29), from ITA s. 111(1)(b), (3)(b), s. 118.1(1) "total charitable
gifts" (c), (3), Taxation Act, 2007 s. 8, 9(21) and tax/personal/2026/federal.json, on.json (nothing grows, so 2028's
amounts are 2026's):

- 2026 as filed: taxable income $20,000 (half the gain). Federal 14% × $20,000 − 14% × $16,452 = $496.72 before the
  gift, which it can use whole: 14% × $200 + 29% × $300 = $115.00, federal $381.72. Ontario 5.05% × ($20,000 −
  $12,989) = $354.06, less the gift's 5.05% × $200 + 11.16% × $300 = $43.58: $310.48, less its tax reduction 2 × $300 −
  $310.48 = $289.52: $20.96. $402.68 in all.
- 2027's $15,000 net capital loss goes back to 2026 (as tax/loss-carry-back): taxable income $5,000, under the basic
  personal amount, so nil tax and nil gift claimed (s. 118.1(3): only what the tax can use; it's the taxpayer's to claim
  later). The refund is $402.68, as without the gift's carry-on.
- 2026 as reassessed leaves its $500 gift not deducted for any year, so it's in 2027's total charitable gifts (s.
  118.1(1) (c): "the 5 preceding taxation years ... to the extent that ... not deducted ... for any preceding taxation
  year"). 2027 has no income: no tax, the gift carried on to 2028.
- 2028: taxable income $20,000 again, the $500 gift claimed: federal $381.72, Ontario $20.96, $402.68 (without the
  carry-on, as filed in 2026, it would be $496.72 + $108.12 = $604.84: $202.16 more).

The engine gives every figure above.
