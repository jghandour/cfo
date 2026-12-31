Checked by hand (2026-11-01), a corporation's gift (ITA s. 110.1(1)(a), read in src/test/resources/law/: the deduction
is limited to 75% of its income for the year, the rest carried forward five years; `tax/corporate/2026/ federal.json`'s
donations).

The plan starts January 1, 2027. OpCo (Alex's, $100,000 of cash) earns $50,000 of active business income a year and pays
a $50,000 gift to a charity on June 1, 2027 (a household expense it pays, `credit` DONATION). No returns or inflation,
so 2027 and 2028 use 2026's files.

- 2027: the deduction is the lesser of the $50,000 and 75% × $50,000 = $37,500; taxable income $12,500, $12,500 carried
  forward. Federal 38% × $12,500 = $4,750, less the 10% abatement $1,250 and the 19% small business deduction $2,375:
  $1,125. Ontario 11.5% × $12,500 = $1,437.50, less its 9.3% deduction (the 2.2% rate from July 1, 2026,
  `tax/corporate/2026/on.json`) $1,162.50: $275. $1,400, due March 31, 2028.
- 2028: the $12,500 carried forward is deducted (under the $37,500 limit): taxable income $37,500. Federal 9% ×
  $37,500 = $3,375, Ontario 2.2% = $825: $4,200.
- Cash: $100,000 + $50,000 − $50,000 = $100,000 at the end of 2027; 2028 adds $50,000 and pays 2027's $1,400: $148,600.
