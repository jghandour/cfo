Checked by hand when added (2026-10-26).

OpCo (HoldCo's; $100,000 of cash, a $30,000 CDA and $3,833.33 of NERDTOH, no income) declares two yearly dividends on
its common shares from July 1, 2026, all HoldCo's: its capital dividend account (CAPITAL) and the dividends that recover
its NERDTOH (NON_ELIGIBLE); no returns or inflation.

- 2026: OpCo pays HoldCo $30,000 of capital dividends, its whole CDA (`cda.reductions` 30,000); HoldCo's CDA rises by
  the $30,000 (a capital dividend received, s. 89(1)).
- The NERDTOH ÷ 38⅓% (ITA s. 129(1), `tax/corporate/2026/federal.json`): $3,833.33 ÷ 0.38333… = $9,999.99 of
  non-eligible dividends; their refund, 38⅓% of $9,999.99 = $3,833.33, empties OpCo's NERDTOH
  (`dividendRefund.nonEligible` 3,833.33).
- HoldCo's Part IV tax on them is its share (all) of OpCo's refund, $3,833.33 (s. 186(1)(b), connected), added to its
  NERDTOH (`partIV.connected.opco`, `nonEligibleRdtoh.additions`).
- 2027: OpCo's CDA and NERDTOH are empty as it starts, so both dividends pay nothing.
