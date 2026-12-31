Checked by hand (2026-12-06), every way worked from the request before the engine's figures were read, from ITA s.
118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(3), (4.1)(a), (5),
(5.1), ss. 70(5), 82(1)(b), 83(2), 84(2), 112(3.2), 121, 164(6), 127.55 and the Taxation Act, 2007 ss. 9(21), 19.1(a.4).

`gifts-carried-back-last-death-with-shares`'s Alex and HoldCo (taxed at Alex's death, December 31, 2027, the plan's
last, s. 70(5)), Alex giving nothing in life but $100,000 to charities by will (`charitableGiftsByWill`, inflation nil).
What this scenario pins is the will's gift reaching each way of the shares at death calculator: each way's final return
claims of the estate's gifts what its own filing takes, and the T3 with the wind-up's dividends, the estate's first,
claims what the year before and that way's final return leave (docs/model/estates.md, shares-at-death.md). The final
return without the shares (federal $13,108.41 before gifts, Ontario $5,945.04, the $750 premium) and the year before are
`gifts-by-will-carried-back`'s, checked there: the year before claims $45,323.23 in every way (the household's run
decides it), so the final return may claim at most $54,676.77.

The shares: HoldCo's $60,000 of cash, no paid-up capital or cost base, a $40,000 capital dividend account, no refundable
tax or GRIP. The gain at death is $60,000, $30,000 taxable; the wind-up's s. 84(2) dividend is $60,000. The estate's
cost is $60,000, its proceeds nil (s. 54 "proceeds of disposition" (j)), its loss $60,000 before s. 112(3.2)(a): the
lesser of the capital dividends and the loss less the taxable dividends, less half the lesser of the loss and the gain
at death ($30,000). Without the shares the estate's T3 has no income: tax nil, whatever gifts it has.

The 2026 tables (2027's and 2028's at 0% inflation): federal 14% to $58,523, 20.5% to $117,045, 26% above; the age
amount $9,208 less 15% of net income over $46,432, so $1,341.85 of it is left at the final return's $98,873 and gone
after $8,945.67 more; Ontario 5.05% to $53,891, 9.15% to $107,785, 11.16% above (its age amount already gone); the gift
credit 14% (5.05%) of the first $200 and 29% (11.16%) of the rest; a non-eligible dividend grossed up 15%, its credits
9/13 of the gross-up and Ontario's 15.2283% of it (s. 19.1(a.4), years after 2026). A graduated rate estate pays no
minimum tax (s. 127.55(f), docs/model/estate-tax.md), nor does the final return (s. 127.55(c)).

- **Double tax**: the wind-up's $40,000 elected a capital dividend (s. 83(2)), $20,000 non-eligible. The estate's loss
  is $60,000 less ($40,000 − $30,000), $50,000, kept in the estate. The final return: taxable income $128,873, federal
  20.5% × $18,172 + 26% × $11,828 + 14% × $1,341.85 of age amount lost = $6,988.40 more, $20,096.81; it would need
  $69,402.79 of gifts, so it claims all $54,676.77, $28 + 29% × $54,476.77 = $15,826.26: federal $4,270.55. Ontario
  9.15% × $8,912 + 11.16% × $21,088 = $3,168.87 more, $9,113.91, less $10.10 + 11.16% × $54,476.77 = $6,089.71:
  $3,024.20 (no surtax under $5,818, the premium still $750), $2,122.96 more than the $901.24 without the shares. The
  T3: $23,000 grossed up, no gifts left; federal $3,220.00 − $2,076.92 = $1,143.08, Ontario $1,161.50 − $456.85 =
  $704.65: $1,847.73. `taxOnShares` $4,270.55 + $2,122.96 + $1,847.73 = $8,241.24.
- **Loss carry-back**: the same wind-up, the estate's $50,000 loss carried back in full (s. 164(6)): $10,000 of the gain
  stays, $5,000 taxable. The final return: federal 20.5% × $5,000 + 14% × $750 = $1,130.00 more, $14,238.41, so it
  claims $200 + ($14,238.41 − $28) / 29% = $49,201.40 and pays no federal tax; Ontario 9.15% × $5,000 = $457.50 more,
  $6,402.54, less $10.10 + 11.16% × $49,001.40 = $5,478.66: $923.88, $22.64 more. The T3 has $100,000 − $45,323.23 −
  $49,201.40 = $5,475.37 of gifts, within 75% of its $23,000: federal $1,143.08 against a $1,557.86 credit, nil; Ontario
  $704.65 − ($10.10 + 11.16% × $5,275.37 = $598.83) = $105.82, the whole claim needed. `taxOnShares` $22.64 + $105.82 =
  $128.46.
- **50% solution**: a capital dividend of $C before the wind-up (T2054 line 100) and the rest, $60,000 − $C,
  non-eligible: the loss is cut by C less $30,000 (where above), so at $30,000 the whole $60,000 is carried back and the
  final return is as without the shares (it claims $45,304.85; nothing more). The T3: $30,000, $34,500 grossed up, and
  $100,000 − $45,323.23 − $45,304.85 = $9,371.92 of gifts (within 75%, $25,875): federal $4,830.00 − $3,115.38 =
  $1,714.62, taken to nil by the $2,687.86 credit; Ontario $1,742.25 − $685.27 = $1,056.98, less $10.10 + 11.16% ×
  $9,171.92 = $1,033.69 (the same at $9,371.91, so the least claim leaving the tax least is that, $0.01 carried
  forward): $23.29. A line 100 below $30,000 raises the dividends (about 3.5¢ a dollar in Ontario tax) with no loss to
  gain; above it, the loss lost is gain on the final return at 22.6% (half of it taxable), the final return's claim as
  the engine holds it (below). `taxOnShares` $23.29 at $30,000.
- The pipeline isn't open: the holding gives no `pipeline`.
- The way: `policy.wayOut` MOST_TO_HEIRS. Every way pays the estate the same $60,000 with no refund forgone, so the most
  to the heirs is the least `taxOnShares`: the 50% solution, `sharesFinalReturnTax` nil, `sharesEstateTax` and
  `taxOnShares` its T3's tax.
- The end of the plan (worked 2026-12-06, before the engine's fix): the household holds $385,120.56, as in
  `gifts-by-will-carried-back` (the same returns and accounts; HoldCo pays the household nothing before the death). The
  estate adds the shares' $60,000, less the final return's tax on them (nil) and its T3's whole tax, the shares' only T3
  ($23.28, the engine's as compared below: there is no CPP death benefit), then pays the probate, $5,040, and the gift,
  $100,000, from what it holds: `afterTaxEstate` $385,120.56 + $60,000 − $23.28 − $5,040 − $100,000 = $340,057.28, and
  `toHeirs` the same (no family shares). The engine had $340,080.56: where the wind-up's dividends were on the estate's
  first T3 it took that T3's tax off only with the CPP death benefit, so with the gifts alone bringing the T3 there its
  tax was never off (`ProjectionInvariantsTest`'s after-tax estate identity found it); fixed in
  `Estate.sharesAndDeathBenefitAfterTax`, and re-recorded: $340,057.28 for both.

Compared with the engine's figures after (2026-12-06; each way's from the shares at death calculator's response to the
projection's last call, the way taken from the scenario's response):

- Double tax and loss carry-back differ, both by one cause: the plan sends the calculator the final return's line 34000
  given (`finalReturns.people[].giftsClaimed` $45,304.85: HouseholdTax holds a year of death's claim as first chosen
  once gifts went back from it), so every way's final return claims $45,304.85 whatever its gain, where
  docs/model/shares-at-death.md and estates.md have each way claim of the `estateGifts` as its own filing takes (s.
  118.1(3), "such amount as the individual claims"). The engine's: double tax, the final return $6,988.40 federal (the
  whole increase, no more credit) and Ontario $9,113.91 − $5,043.80 = $4,070.11, $10,157.27 more, its T3 claiming
  $6,423.53 of the $9,371.92 the held claim leaves, which takes the $1,847.73 to nil: `taxOnShares` $10,157.27 (worked:
  $8,241.24); loss carry-back, the final return $1,130.00 + $457.50 = $1,587.50 more, its T3 nil on the same gifts:
  $1,587.50 (worked: $128.46). Each engine figure follows from the held claim as above, so the difference is the hold
  alone. Releasing the hold for the shares request alone (where only the estate's gifts went back) was tried: the
  projection then stops, the 50% solution's line 100 moving once the final return may claim more (a gain on the final
  return with the gift credit at 11.16% against Ontario's 9.15% costs nothing), so the gain deemed after the carry-back
  is decided differs from the one it was decided on ("The shares at death deem other gains once the carry-backs decided
  on them are in": 0.00, then 0.26). Left for the coordinator: the hold and the carry-back's decision need settling
  together. The way taken doesn't move here (the 50% solution is least on either reading).
- 50% solution: the engine's line 100 is $29,999.96, its non-eligible dividend $30,000.04: the gross-up, $4,500.006,
  goes to $4,500.01 at the cent, and Ontario's credit on it, $685.2750, to $685.28, so its T3's tax is $23.28, a cent
  less than at $30,000 (four cents more of dividends cost 0.14¢; a line 100 a cent to three cents under $30,000 leaves
  the gross-up at $4,500.00). The loss is still uncut (under $30,000), the final return as without the shares. The
  engine's is the least to the cent, so it is right: `sharesEstateTax` and `taxOnShares` $23.28, its T3 `netIncome`
  $34,500.05, `donationsClaimed` $9,371.91 and $0.01 carried forward, federal credit $2,687.85 (29% of $9,171.91).
- The way taken: FIFTY_PERCENT_SOLUTION, as worked.

The held claim released (2026-12-06, a trial, not kept): the projection's second shares request (the year before's
$45,323.23 in, the final return's `estateGifts` $54,676.77, `giftsClaimed` left out) given to the shares at death
calculator alone gives double tax $8,241.24 and loss carry-back $128.46, as worked; the 50% solution $23.28 at line 100
$30,000.26 (T3 `donationsClaimed` $9,371.82) and at $29,999.96, a tie, $23.29 at $30,000.00 and $23.31 at $30,000.52.
The first request (before the year before's carry-back: nothing claimed there, `estateGifts` $100,000) has the 50%
solution at nil, its T3 left gifts enough at every line 100 up to $30,000, so line 100 $30,000 and no gain.
