Checked by hand when added (2026-10-25).

Alex realizes a $40,000 gain on purpose in 2026 and in 2027 sells $30,000 of a holding that cost $60,000: a $30,000
capital loss, a $15,000 net capital loss with no gains that year to deduct it from. It's carried back (s. 111(1)(b),
T1A) to 2026, against that year's taxable gains:

- 2026 as filed: taxable income $20,000 (half the gain). Federal 14% × $20,000 − 14% × $16,452 = $496.72
  (tax/personal/2026/federal.json); Ontario 5.05% × $20,000 − 5.05% × $12,989 = $354.06, less its tax reduction 2 × $300
  − $354.06 = $245.94: $108.12; no health premium (tax/personal/2026/on.json). $604.84, owing at its year end.
- With the $15,000 deducted, 2026's taxable income is $5,000, under the basic personal amount: no tax. The refund is
  $604.84, paid with 2027's balance (−$604.84 owing at 2027's end, settled April 30, 2028).
- 2027's return carries out $15,000 (as filed), all carried back: none is left to deduct after (2029's $5,000 gain
  deducts nothing).

2026-10-25: loss harvesting (on by default) would realize the fund's loss at the end of 2026 against that year's gain,
leaving nothing to carry back; this scenario turns it off (harvestLosses false) to keep testing the carry-back. Its
numbers are unchanged.

2026-10-25: the year's sources show the personal tax refunded (taxRefunds: what each person got back on a day, net of
what they paid on it), counted under no source before. 2028: the 604.84 carried back, on April 30 (2027's taxOwing). No
other number moved.
