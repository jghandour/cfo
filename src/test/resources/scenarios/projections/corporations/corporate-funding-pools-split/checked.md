# corporate-funding-pools-split

A corporation's pools apart in the funding order: HoldCo's CDA, then the TFSA, then HoldCo's non-eligible dividends.

Checked by hand (2026-10-26), 2026:
- $100,000 of spending, chequing empty: HoldCo pays $50,000 of capital dividends, its whole CDA (`cda.reductions`
  50,000), then the TFSA its $30,000, then HoldCo $20,000 of non-eligible dividends. With the pools together (AUTO's
  order) HoldCo would have paid it all and the TFSA nothing.
- The $20,000 grossed up 15%: $23,000 taxable. Federal (`tax/personal/2026/federal.json`): 14% × $23,000 = $3,220, less
  the basic personal amount's credit (about $2,303) and the dividend tax credit (9.0301% × $23,000 = $2,076.92): nil.
  Ontario's credit (`tax/personal/2026/on.json`) 2.9863% × $23,000 = $686.85 (`dividendTaxCredit` $2,763.77 =
  $2,076.92 + $686.85) leaves no Ontario tax; the health premium is 6% of ($23,000 − $20,000) = $180, the year's tax.
