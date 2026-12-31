Checked by hand (2026-11-30), worked from the law before the engine's fix ran (s. 70(5)(a), 70(5.3), 89(1) "capital
dividend account" (d), read in src/test/resources/law/), the value at Alex's death; the way taken and the shares' tax
worked after the engine ran (below).

shares-at-death-subsidiary-closed-at-death's plan (OpCo: $100,000 of cash and a $100,000 CDA, all of it HoldCo's,
closing on Alex's death, December 31, 2026; Alex's HoldCo shares at nil cost), with a term policy on Alex that OpCo
owns: a $200,000 death benefit, an adjusted cost basis of $10,000, paid on the day of the death.

- The plan's year: OpCo receives the $200,000 on December 31, before its closing (its CDA up $190,000, the proceeds less
  the basis), and its closing pays HoldCo everything.
- Alex's shares immediately before the death (s. 70(5)(a)): OpCo stands as it was before its closing, and the policy on
  Alex's life is valued at its cash surrender value, nil for a term policy (s. 70(5.3)), its proceeds not yet received
  then and left out of the value. OpCo is worth its $100,000, wound up into HoldCo, and Alex's shares $100,000.00, all
  gain: `sharesGain` $100,000.
- The estate's wind-up the day after: HoldCo holds the $300,000 OpCo's closing paid it (its cash and the proceeds), paid
  out to the estate: `shares` $300,000.00.

Once the engine ran: it agreed with every figure above. Before the fix, the request left out the policy of OpCo, which
the estate's wind-up no longer lists, so the value kept the proceeds: $300,000 and a $300,000 gain.

The way taken and the shares' tax, worked after the engine ran (2026-11-30; s. 84(2), 83(2), 112(3.2), 164(6), 82(1),
121, Taxation Act, 2007 s. 8(3), 19.1, read in src/test/resources/law/; the rates from the reference files for 2026 and
the estate's 2027). HoldCo holds $300,000 and a $290,000 CDA ($100,000 + the $190,000 of proceeds over the basis, paid
up to it as OpCo's capital dividend; OpCo's other $10,000 a non-eligible dividend with no Part IV, OpCo having no
refund); no GRIP, no RDTOH, paid-up capital nil. The estate's wind-up in 2027 is a $300,000 deemed dividend (s. 84(2)),
`c` of it elected a capital dividend (s. 83(2), up to the $290,000), the rest non-eligible; the estate's shares cost
$100,000 and are disposed of for nil: a $100,000 loss. s. 112(3.2)(a) takes off the lesser of `c` and the loss less the
taxable dividends ($100,000 − ($300,000 − `c`)), past half the lesser of the loss and Alex's $100,000 gain ($50,000):
nothing up to `c` = $250,000, then `c` − $250,000. What's left is carried back to the final return (s. 164(6)).

- Each dollar of capital dividend given up adds a dollar of non-eligible dividend on the estate's T3 (2027, graduated
  rates): federal 14% × 1.15 less the credit 9/13 × 0.15, 5.715%; Ontario 5.05% × 1.15 less 15.2283% × 0.15 (s. 19.1,
  years ending after 2026), 3.5233%: 9.2383%. Past `c` = $250,000 it adds a dollar of loss carried back, taking half a
  dollar of gain off the final return: at the final return's margin 14% federal, and Ontario's 5.05% doubled while its
  tax reduction runs out ($300 × 2 less the basic tax, s. 8(3)), so 12.05%; nil Ontario below $300 of basic tax, 7%. So
  the most to the heirs carries back the loss until Ontario's basic tax is $300: taxable income $12,989 + $300 / 5.05% =
  $18,929.60, a $37,859.20 gain kept, $62,140.80 of loss carried back, `c` $287,859.20, $12,140.80 of non-eligible
  dividends: `sharesWay` FIFTY_PERCENT_SOLUTION.
- The final return: federal 14% × ($18,929.60 − $16,452) = $346.86; Ontario 5.05% × ($18,929.60 − $12,989) = $300.00
  less its $300 reduction, nil; no health premium under $20,000: `sharesFinalReturnTax` $346.86.
- The estate's T3: $12,140.80 grossed up to $13,961.92; federal $1,954.67 less $1,260.78, $693.89; Ontario $705.08 less
  $277.33, $427.75: `sharesEstateTax` $1,121.64, `taxOnShares` $1,468.50.
- Against it: the double tax (all $290,000 elected, no carry-back) taxes $50,000 on the final return ($7,165.78, as
  shares-at-death-subsidiary works it) and $10,000 of dividends ($923.87: federal $1,610.00 less $1,038.46, Ontario
  $580.75 less $228.42), $8,089.65; the loss carry-back with all $290,000 elected carries back $60,000, $20,000 taxable
  ($496.72 federal; Ontario $354.06 less $245.94, $108.12: $604.84) plus the same $923.87, $1,528.71. Both cost more
  than $1,468.50, leaving the heirs less.

The engine agreed with every figure: `afterTaxEstate` and `toHeirs` $298,531.50.
