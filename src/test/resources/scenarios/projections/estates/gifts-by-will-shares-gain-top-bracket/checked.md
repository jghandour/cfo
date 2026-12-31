Checked by hand when added (2026-12-06), before the engine ran, from ITA ss. 54 "proceeds of disposition" (j), 70(5),
82(1)(b), 84(2), 117(2), 118(1)(a), (2), 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)(A), "total gifts" (a)(ii),
(iii), 118.1(3), (4.1)(a), (5), (5.1), 121, 127.55(c), 164(6) and the Taxation Act, 2007 ss. 3, 9(21), 16,
19.1(a.4), 33.

`gifts-by-will-last-death-with-shares`'s Alex (a $100,000 salary in 2026 and 2027, dying December 31, 2027, the plan's
last year, s. 70(5)) with two changes: the will gives $20,000 to charities, and HoldCo, Alex's alone, holds $610,000 of
cash, its 100 common shares with $600,000 of paid-up capital and a nil cost to Alex (no capital dividend account,
refundable tax or GRIP). What this scenario pins is a shares gain past the top bracket's threshold with the gifts short
of the final return's tax: the final return claims them all, credited at the highest individual percentage where its
taxable income passes the threshold (s. 118.1(3), C and D(b)(ii)), and nothing goes back. The 2026 and 2027 returns
without the shares are `gifts-by-will-carried-back`'s (2027's federal tax before gifts $13,108.41, Ontario $5,945.04
after its $892.31 of credits); the 2026 and 2027 tables are the 2026 files' (inflation nil): federal 14% to $58,523,
20.5% to $117,045, 26% to $181,440, 29% to $258,482, 33% above, the basic personal amount $16,452 phased to $14,829
between the last two thresholds; Ontario 5.05% to $53,891, 9.15% to $107,785, 11.16% to $150,000, 12.16% to $220,000,
13.16% above, its surtax 20% of its tax past $5,818 and 36% past $7,446, its health premium $900 past $200,000 of
taxable income.

- **The gifts before the shares**: the final return without the gain can use $45,304.85 of gifts; it claims all $20,000
  (federal credit $28 + 29% × $19,800 = $5,770.00, $7,338.41 left; Ontario $10.10 + 11.16% × $19,800 = $2,219.78,
  $3,725.26 left, no surtax, the $750 premium): nothing goes back (no `giftCarryBacks`), 2026 as filed ($19,836.49).
- **The shares**: worth the $610,000 HoldCo holds, a gain at death of $610,000. The wind-up returns the $600,000 of
  paid-up capital and pays a $10,000 s. 84(2) dividend, non-eligible, $11,500 grossed up. The estate's cost $610,000,
  its proceeds $600,000 (the deemed dividend left out, s. 54 (j)): a $10,000 loss, uncut (no capital dividends, s.
  112(3.2)).
  - Loss carry-back: the whole $10,000 back (s. 164(6); each dollar takes gain off the final return at its top rate):
    $600,000 of gain stays, $300,000 taxable.
  - 50% solution: no CDA, so its capital dividend is nil, and it is the loss carry-back exactly.
  - Double tax: the whole $610,000 on the final return and the T3's loss kept unused: $5,000 more taxable at the top
    rate than the loss carry-back, the T3 the same.
  - The way: MOST_TO_HEIRS, the least `taxOnShares`; the loss carry-back and the 50% solution tie, and the first in the
    policy's order, LOSS_CARRY_BACK, is taken.
- **The final return with the gain**: taxable income $98,873 + $300,000 = $398,873 (net income the same; the age amounts
  gone). Federal tax on it: $8,193.22 + $11,997.01 + $16,742.70 + $22,342.18 + 33% × $140,391 = $46,329.03, $105,604.14;
  credits 14% × ($14,829 + $3,519.45 + $1,161.12 + $1,501 = $21,010.57) = $2,941.48: $102,662.66. The gifts: D(b) the
  lesser of $19,800 and $398,873 − $258,482 = $140,391, so $19,800 at 33%: $28 + $6,534.00 = $6,562.00 of credit, all of
  them claimed (the federal tax needs more): $96,100.66. Ontario: $2,721.50 + $4,931.30 + $4,711.19
  + $8,512.00 + 13.16% × $178,873 = $23,539.69, $44,415.68 at the cent (the brackets' sum, unrounded, $44,415.6773),
    less $892.31 and the gift credit $2,219.78 (Ontario has no high rate): $41,303.59; surtax 20% × $35,485.59 + 36% ×
    $33,857.59 = $7,097.12 + $12,188.73 = $19,285.85: $60,589.44; the premium $900. Its tax $157,590.10, against
    $11,813.67 without the shares: `sharesFinalReturnTax` $145,776.43. Ontario's s. 9(21) gift credit raise doesn't
    reach it: every return claims all the gifts it has, past no federal need.
- **The T3** (the estate's first, the dividend its only income, no gifts left): federal 14% × $11,500 = $1,610.00 less
  9/13 × $1,500 = $1,038.46: $571.54; Ontario 5.05% × $11,500 = $580.75 less 15.2283% × $1,500 = $228.42 (the 2027 rate,
  s. 19.1(a.4)): $352.33, no surtax: `sharesEstateTax` $923.87. `taxOnShares` $146,700.30.

Compared with the engine's figures after it ran (2026-12-06): every figure above as worked (2027's Schedule 9
`atTopRate` $19,800, `topRateCredit` $6,534, `taxableIncomeAboveThreshold` $140,391). Read from the response: the
probate, $4,485, and `afterTaxEstate` $795,587.45.
