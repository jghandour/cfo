Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(C),
(c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(3), (4.1)(a), (5), (5.1), ss. 70(5), 82(1)(b), 83(2), 84(2),
112(3.2), 121, 164(6) and the Taxation Act, 2007 ss. 9(21), 19.1(a.4).

`gifts-by-will-last-death-with-shares` (Alex, HoldCo's $60,000 of cash with a $40,000 capital dividend account, a will
giving $100,000 to charities) with the plan starting on January 1, 2027, the death in its first year: no year before is
filed in the plan, so nothing goes back, and each way of the shares at death has all $100,000 of the estate's gifts for
its final return to claim of, its T3 the rest. What this scenario pins is the shares at death with a gift by will and no
year before. The final return without the shares is `gifts-by-will-first-year`'s ($45,304.85 claimed, federal nil,
Ontario $901.24, the $750 premium); the tables, the wind-up and the estate's loss are as worked in
`gifts-by-will-last-death-with-shares`.

- Double tax: $30,000 of taxable gain; the final return's federal tax before the gifts $13,108.41 + $6,988.40 =
  $20,096.81, taken by a claim of $200 + ($20,096.81 − $28) / 29% = $69,402.79; Ontario $9,113.91 less $10.10 + 11.16% ×
  $69,202.79 = $7,733.13: $1,380.78, $479.54 more than without the shares. The T3, $23,000 grossed up, has $30,597.21 of
  gifts within 75% ($17,250): federal $1,143.08 and Ontario $704.65 both taken to nil. `taxOnShares` $479.54.
- Loss carry-back: $5,000 taxable; federal $14,238.41 taken by $49,201.40; Ontario $6,402.54 − ($10.10 + 11.16% ×
  $49,001.40 = $5,478.66) = $923.88, $22.64 more; the T3 (the same $23,000) has $50,798.60, its tax nil. `taxOnShares`
  $22.64.
- 50% solution: line 100 $30,000, the whole loss carried back, the final return as without the shares; the T3 on $34,500
  has $54,695.15 of gifts, within 75% ($25,875) more than its federal $1,714.62 and Ontario $1,056.98 need, so its tax
  is nil. Every line 100 from there down gives nil too (the T3 has gifts to spare) and one above it leaves gain on the
  final return: the largest, $30,000 (`policy.fiftyPercentSolutionCapitalDividend` MOST_TO_ESTATE). `taxOnShares` nil.
- The way: FIFTY_PERCENT_SOLUTION (`sharesWay`), `sharesFinalReturnTax` and `sharesEstateTax` nil; the T3 claims the
  least of the gifts that leaves its tax nil, the rest carried forward and lost.
- The estate: `afterTaxEstate` (and `toHeirs`) is the household's end of the plan plus the shares' $60,000, less the
  probate and the gift.

Checked against the engine's response after it ran (2026-12-06): every figure above as worked; the T3's least claim
leaving its tax nil, $9,580.61 (Ontario's $1,056.98 needs $200 + $1,046.88 / 11.16% = $9,580.65, $9,580.61 enough at the
cent), $45,114.54 carried forward; the household's end of the plan, $292,541.19, and the probate, $3,645 (the shares not
in it, as in `gifts-by-will-last-death-with-shares`), read from it: `afterTaxEstate` $248,896.19.

Checked again (2026-12-07), when the line 100 search's ceiling took off the least the final return's tax can be with the
loss carried back (it had run out of its evaluations at $30,000, $1.83 at stake): the largest line 100 leaving the heirs
the most is $30,003.54, not $30,000. Past $30,000 the s. 112(3.2)(a) stop-loss is the capital dividend past half the
loss, so line 100 $30,003.54 leaves $59,996.46 to carry back and $3.54 of gain on the final return ($1.77 taxable),
which its credits take whole: federal tax on taxable income $16,464.97 + $0.36 = $16,465.33, taken by the gifts' claim
grown $1.38 to $45,306.23 (credit $13,108.81) less the age amount's $0.27 cut (15% of the $1.77); Ontario $6,837.35 +
$0.16, its donation credit $0.16 more: $901.24 and the $750 premium, $1,651.24 as without the shares. The T3 on
$29,996.46 of taxable dividends ($34,495.93 grossed up) claims $9,579.44 of gifts to take its tax to nil, $45,114.33
carried forward. `taxOnShares`, `toHeirs` and `afterTaxEstate` as before, every line 100 from nil to $30,003.54 leaving
the heirs the same $60,000 (the ceiling: the payout less the least final return tax, $1,651.24, plus the tax without the
shares, the same); the search, its ties to the largest, settles there.

The tie's end, the next cent (2026-12-07, worked after the engine, the outcome at line 100 $30,003.55 read from it): the
stop-loss takes $3.55, so $59,996.45 is carried back and $3.55 of gain stays, $1.775 taxable, $1.78 at the cent (taxable
income $98,874.78). Federal tax on taxable income moves by 20.5% of a cent, under half a cent, so it and the gifts'
claim stay ($16,465.33, $45,306.23); Ontario's tax on taxable income, 9.15% of the cent more, crosses a half cent
($6,837.51 to $6,837.52), its credits as they were, so Ontario's tax is $901.25 and the final return's $1,651.25: the
tax on the shares $0.01 and the heirs $59,999.99, below the $60,000 every line 100 up to $30,003.54 leaves. So
$30,003.54 is the last line 100 at the best, as the search settles on.
