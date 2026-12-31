Checked by hand when added (2026-10-30), against ITA s. 125(5.1)(a) (read at Justice Laws 2026-10-30): C is "(ii) if, in
the particular taxation year, the corporation is not associated with any corporation but was associated with one or more
corporations in the preceding taxation year, the taxable capital employed in Canada ... of the corporation for the
particular taxation year"; the reduction A × B ÷ $90,000, B = 0.225% × (C − $10 million), so a $500,000 limit falls by
$500,000 × (C − $10M) / $40M.

OpCo, Alex's, alone in 2026 (no associated group) but associated last year (`opening.associated`), opens with $100,000
of cash and last year's taxable capital $33,236,400, and earns $1,000,000 of business income a year. No instalments in
2026 (no tax last year), no dividends, no returns. Alex dies at the end of 2027.

2026, under (ii):
- The year end: its tax T is owed, so its net assets are $100,000 + $1,000,000 − T and its taxable capital (the
  opening's moved by its net assets) C = $34,236,400 − T.
- Its limit L = $500,000 × ($50M − C) / $40M, Ontario's the same grind as built. The rates: federal 38% − 10% abatement,
  less 19% small business deduction on L and 13% general reduction on the rest; Ontario 11.5% less its small business
  deduction, 11.5% less its rate, which is 3.2% to June 30 and 2.2% from July 1 (`tax/corporate/2026/on.json`), by days
  3.2% × 181/365 + 2.2% × 184/365 = 2.695890%. So T = $265,000 − (26.5% − 9% − 2.695890%) × L = $265,000 − 14.804110% ×
  L.
- Together: 80 L = $50M − $34,236,400 + $265,000 − 0.14804110 L, L = $16,028,600 / 80.14804110 = $199,987.42. Federal:
  $380,000 − $100,000 − 19% × $199,987.42 ($37,997.61) − 13% × $800,012.58 ($104,001.64) = $138,000.75. Ontario:
  $115,000 − 8.804110% × $199,987.42 ($17,607.11) = $97,392.89. T = $235,393.64.
- Net assets $1,100,000 − $235,393.64 = $864,606.36; C = $33,236,400 + $764,606.36 = $34,001,006.36, and $500,000 ×
  $15,998,993.64 / $40M = $199,987.42 again. Owed at the year end, due February 28, 2027: two months, the test of s.
  248(1) "balance-due day" (d)(i)(C)(I) being last year's taxable income against last year's business limit, which the
  opening leaves out, so the engine takes this year's ($1,000,000 against $199,987.42; a departure, on docs/roadmap.md).
  The GRIP takes 72% × $800,012.58 = $576,009.06. Next year's limit on that capital: $199,987.42.

2027, under (i) (alone both years): C is 2026's, $34,001,006.36, so L = $199,987.42 again; federal $138,000.75 as in
2026, Ontario $115,000 − 9.3% × $199,987.42 ($18,598.83) = $96,401.17: T = $234,401.92.

Before (C last year's, $33,236,400, in 2026): L = $500,000 × $16,763,600 / $40M = $209,545, federal $280,000 −
$39,813.55 − $102,759.15 = $137,427.30, Ontario $115,000 − $18,448.57 = $96,551.43: T = $233,978.73, $1,414.91 less.

The figures were first worked with Ontario's 3.2% for the whole year ($200,000 and $236,400) and redone with the July 1
rate once the engine's lines showed the cut; the engine gives the redone figures to the cent. Alex's estate isn't worked
here.
