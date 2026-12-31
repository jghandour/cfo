Checked by hand (2026-11-01), the deemed disposition at a death with no spouse (ITA s. 70(5)) and the tax and probate it
brings.

Alex, single, holds $400,000 of investments with no cost base (a summary, nothing growing) and dies at the end of 2027,
66. No inflation, so 2027 uses 2026's files.

- 2026: no income, no tax.
- 2027: the investments are deemed sold at $400,000, a $400,000 gain, $200,000 taxable. Federal (`tax/personal/2026/
  federal.json`): 14% × $58,523 + 20.5% × $58,522 + 26% × $64,395 + 29% × $18,560 = $42,315.33, less 14% × the basic
  personal amount at $200,000 ($16,452 less $1,623 × $18,560 / $77,042, $16,061.01: its reduction from $181,440 to
  $258,482) = $2,248.54; the age amount is nil at this income: $40,066.79. Ontario (`tax/personal/2026/on.json`):
  $2,721.50 + 9.15% × $53,894 + 11.16% × $42,215 + 12.16% × $50,000 = $18,443.99, less 5.05% × $12,989 = $655.94,
  $17,788.05; surtax 20% × $11,970.05 + 36% × $10,342.05 = $6,117.15: $23,905.20; the health premium $750 (at $200,000).
  Total $64,721.99, settled in the year from the investments ($64,310.49) and the year's $411.50 of credits.
- Probate (`tax/estate/on.json`): the will has the $400,000 and the $411.50 of credits, $400,411.50: 1.5% × $351,000 =
  $5,265.
