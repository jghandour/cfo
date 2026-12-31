Checked by hand when added (2026-11-11), before the engine ran, against ITA s. 54 "proceeds of disposition" (j), 40(3),
53(2)(a)(ii), 84(2), 88(1)(b), 112(1), 129(1)(a) and 186(1)(b) (the stored ITA): at the last death a parent's
hypothetical wind-up has a capital gain on its subsidiary's shares where the paid-up capital returned exceeds its cost
base, which the projection now gives the corporate tax calculator (`windUp.subsidiaries[]`' `sharesAdjustedCostBase`,
`sharesPaidUpCapital`, `dividendsReceived`, `parent`).

Alex (dies at the end of 2026, the last death) holds HoldCo (no shares entered, no cost, no paid-up capital); HoldCo
holds all of OpCo's 100 common shares, their paid-up capital $30,000, its cost base $10,000. OpCo holds $66,814.86 of
cash; neither has notional accounts. No income, no inflation.

- OpCo's wind-up from 2026's year end: nothing to sell, no tax, no RDTOH: it pays HoldCo $66,814.86, $30,000 its paid-up
  capital back (no dividend on it, s. 84(2)), $36,814.86 a non-eligible dividend, deducted by HoldCo (s. 112(1)), its
  Part IV nil (s. 186(1)(b): OpCo has no refund).
- HoldCo holds all of OpCo's shares, so OpCo winds up into it under s. 88(1): the $30,000 returned comes off its $10,000
  cost base, the $20,000 past it a gain (s. 53(2)(a)(ii), 40(3)), and the shares are disposed of at the cost base left,
  nil (s. 88(1)(b)(ii)); the same $20,000 as s. 54's proceeds ((j): $30,000, the dividend left out) less the cost. Its
  taxable capital gain, $10,000, is aggregate investment income: Part I federal 38% − 10% + 10⅔%, $3,866.67, Ontario
  11.5%, $1,150.00, $5,016.67; its non-eligible RDTOH 30⅔%, $3,066.67; its CDA the gain's untaxed half, $10,000.
- HoldCo's payout P = $66,814.86 − $5,016.67 + its refund: a $10,000 capital dividend, the rest non-eligible, whose 38⅓%
  (over $20,000) is past the $3,066.67 RDTOH, so the refund is all of it: P = $64,864.86. Alex's shares are worth
  $64,864.86 at death (the engine before this, with no gain: $66,814.86).
- Alex's final return: the shares' gain $64,864.86 (no cost), $32,432.43 taxable, the return of
  shares-at-death-pipeline-corporate-residual-capital: $3,519.15.
- The ways: the pipeline taxes only that gain, $3,519.15. The loss carry-back takes the gain off the final return (the
  estate's loss $64,864.86, its proceeds the nil paid-up capital, no stop-loss cut: the $10,000 capital dividend is
  within half the lesser of the loss and the gain, s. 112(3.2)(a)) and taxes the $54,864.86 non-eligible dividend in the
  estate, grossed up 15% to $63,094.59, with no basic personal amount: federal about $9,130 less a $5,697 credit,
  Ontario about $3,564 less $1,884, some $5,100; the 50% solution the same (the CDA is under its limit); the double tax
  both. The pipeline is the least.
- The pipeline pays no taxable dividend, so HoldCo keeps its $3,066.67 refund (`dividendRefundForgone`): the estate gets
  $61,798.19, what HoldCo holds after its tax. The estate: `shares` and `secondaryWill` $61,798.19, `taxOnShares`
  $3,519.15. End of plan: `afterTaxEstate` and `toHeirs` $61,798.19 − $3,519.15 = $58,279.04 (chequing nil).
