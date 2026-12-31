Checked by hand (2026-12-04), the dividends' amount read from the engine's run (each growth's accrual at the cent), the
rest worked from the law: HoldCo buys $10,000 of ACME, a public corporation's common shares, on February 1, 2026, at a
0% return with a 6% eligible dividend yield reinvested, and sells it all for $10,000 on December 1.

- The dividends: $498.26 of eligible dividends received (Schedule 3, deductible under s. 112(1) in full: line
  `taxableDividendsDeductible` $498), each reinvested into more ACME shares, so the value stays $10,000 (the return
  includes them) and the cost base rises by those reinvested before the sale: $10,498.08.
- The loss without s. 112(3) (s. 40(1)): $10,000 − $10,498.08 = −$498.08 (the account's `realizedGain`).
- s. 112(3)(b): the taxable dividends deductible under s. 112 that HoldCo received on the shares sold. Every lot (the
  February 1 purchase and each reinvestment) was acquired after December 1, 2025, so none was owned throughout the 365
  days that ended immediately before the sale: (3.01)(b) fails and every dividend counts, though HoldCo held 5% or less
  of each class. They are more than the loss, so it's deemed nil: Schedule 6 nil (`capitalGainsOrLosses`), no allowable
  capital loss, no net capital loss carried forward, the CDA untouched.
- Without s. 112(3) the $498.08 loss would have been on Schedule 6, $249.04 allowable, a net capital loss carried
  forward (no gains to use it on).
