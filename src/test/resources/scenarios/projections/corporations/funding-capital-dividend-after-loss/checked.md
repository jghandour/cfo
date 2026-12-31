Checked by hand when added (2026-11-09), against ITA s. 83(2)(a), s. 89(1) "capital dividend account" (a) and the
owner's design (docs/model/corporations.md, Dividends and pools: a capital dividend the plan decides takes no more than
the CDA immediately before it is payable, the rest from the next source in the funding order).

As class-dividend-pool-past-cda-part-iii, but HoldCo pays no class dividend: Alex's $10,000 of bills on September 1,
2026 are funded by HoldCo, its funding order the CDA, then non-eligible. HoldCo opens with a $10,000 CDA, $20,000 of
cash and XEQT worth $10,000 at a cost of $14,000; March 1 sells the XEQT, a $4,000 loss.

- The CDA immediately before September 1: $10,000, less $2,000 of its gains part (the loss's half not allowed,
  `tax/corporate/2026/federal.json`): $8,000.
- The first run draws the $10,000 as a capital dividend (the CDA at the year's start) and the corporate tax calculator
  finds $2,000 of it past the account; the plan cuts $2,000 from the CDA from September 1 on and runs again. The draw is
  then $8,000 of capital dividend and, from the next source, $2,000 non-eligible: nothing past the CDA, no election, no
  Part III tax. The CDA: $10,000 opening, −$2,000 additions, $8,000 paid: closing nil.
- Alex: $8,000 tax-free and $2,000 non-eligible, grossed up 15% to $2,300 of taxable dividends; no tax, the basic
  personal amounts covering the income.
- HoldCo's cash $20,000 + $10,000 − $10,000 = $20,000 at 2026's end, its net assets $20,000.

Alex's estate isn't worked here.
