Checked by hand when added (2026-10-26).

HoldCo ($100,000 of cash, $50,000 of business income, a $20,000 CDA and $3,833.33 of NERDTOH) is held half by Alex,
active in its business, and half by Sam, who isn't; both 60. It declares two yearly dividends on its common shares from
July 1, 2026: its capital dividend account (CAPITAL) and the dividends that recover its NERDTOH (NON_ELIGIBLE).

- 2026: HoldCo pays $20,000 of capital dividends, its whole CDA (`cda.reductions` 20,000), and $3,833.33 ÷ 38⅓% (ITA s.
  129(1), `tax/corporate/2026/federal.json`) = $9,999.99 non-eligible, whose refund ($3,833.33) empties its NERDTOH;
  each holder gets half: $10,000 capital and $5,000 non-eligible (the cents to the rounding), reported from HoldCo.
- Alex: $5,000 non-eligible grossed up 15% (`tax/personal/2026/federal.json`) is $5,750 taxable, under the basic
  personal amount: no tax.
- Sam: HoldCo carries on a business Sam isn't active in, and Alex isn't 65, so Sam's taxable dividends are split income
  (TOSI): $5,750 at the top rates less the dividend tax credit only (`tax/personal/2026/federal.json` and `on.json`).
  Federal 33% × $5,750 = $1,897.50 less 9.0301% × $5,750 = $519.23: $1,378.27; Ontario 13.16% × $5,750 = $756.70 less
  2.9863% (Taxation Act, 2007 s. 19.1) × $5,750 = $171.71: $584.99; $1,963.26 in all (`splitIncomeTax`), with the TOSI
  warning. The capital dividend isn't taxable, so not split.
