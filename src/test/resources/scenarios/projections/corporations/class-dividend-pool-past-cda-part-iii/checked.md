Checked by hand when added (2026-10-30), against ITA s. 83(2)(a), s. 89(1) "capital dividend account" (a) and s. 184(2)
(read at Justice Laws: "a tax under this Part equal to 3/5 of the excess").

HoldCo (Alex's) opens with a $10,000 CDA (its gains part the same), $20,000 of cash and XEQT worth $10,000 at a cost of
$14,000, and pays its CDA to Alex as a class dividend (`CAPITAL_DIVIDEND_ACCOUNT`) on July 1, 2026. No returns, no loss
harvesting; Alex dies at the end of 2026.

- The pool dividend is worked out as the year starts: the whole $10,000 CDA.
- March 1 sells the XEQT, a $4,000 loss: the CDA's gains part $10,000 − $2,000 = $8,000, so the CDA immediately before
  July 1 is $8,000 and $2,000 of the dividend is past it. No declared dividend takes the election (s. 184(3)): Part III
  tax 3/5 × $2,000 = $1,200 (`partIIITax`, EXCESSIVE_CAPITAL_DIVIDEND $2,000), its net tax and balance ($1,200, due
  February 28, 2027). The loss is a net capital loss; no Part I tax.
- The CDA: $10,000, the gains part's −$2,000, and the $8,000 within it paid: closing nil. Alex receives $10,000 of
  capital dividends (tax-free).
- Cash: $20,000 + $10,000 − $10,000 = $20,000 at 2026's end, $18,800 once the $1,200 is paid in 2027.

Alex's estate isn't worked here.

Checked by hand 2026-11-09, a dividend out of the CDA pool no more than the CDA immediately before it is payable (ITA s.
83(2)(a); the owner's design, docs/model/corporations.md, Dividends and pools), so never past it and never elected:
- The first run pays July 1's $10,000 and the corporate tax calculator finds $2,000 of it past the account (the CDA
  immediately before is $8,000, March's $4,000 loss having taken $2,000 of its gains part); the plan cuts that $2,000
  from the pool's CDA from July 1 on and runs again. July 1 then pays $8,000, all of it a capital dividend: nothing past
  the CDA, no election (no CAPITAL_DIVIDENDS_ELECTED_TAXABLE), no Part III tax. The CDA closes nil.
- HoldCo's cash $20,000 + $10,000 − $8,000 = $22,000 at 2026's end, its net assets $22,000: at Alex's death the shares
  are $22,000 (`shares`, `secondaryWill`, `sharesGain`, was $20,000).
- Alex receives $8,000 of capital dividends and no taxable one (no gross-up, no dividend tax credit); the primary will
  $8,411.50, $2,000 less than the $10,411.50 with the $2,000 paid as a taxable dividend.
