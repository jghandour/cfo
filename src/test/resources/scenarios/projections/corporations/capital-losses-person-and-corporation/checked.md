Checked by hand when added (2026-10-18):

> Scenario capital-losses-person-and-corporation (hand-checked): each opens with $30,000 and realizes a $40,000 gain,
> deducts $20,000 (half the gain) and carries $10,000 into the next year; non-registered-details and
> corporations-capital-losses show the new amounts ($5,000 carried from a $10,000 loss; $4,000 deducted).

The half: `tax/personal/2026/federal.json`'s capitalGainsInclusionRate, and the corporation's
`tax/corporate/2026/federal.json` capitalDividendAccount.capitalGainsNonTaxableShare.
