Checked by hand when added (2026-12-01), worked from OBCA s. 38(3) before the fix ran (the figures below were written in
the roadmap's entry for it, then the engine run).

Alex, retired, spends $6,000 a month, paid on the first, and draws capital dividends on HoldCo for it (its opening CDA
of $500,000 makes every dividend a tax-free capital dividend). HoldCo holds $60,000 of cash and pays $12,000 a year of
running costs, accrued by the day and paid at each month's end. Alex is also declared a $60,000 capital dividend on
March 15 each year. No returns or inflation; Alex dies in 2027.

- 2026, January to March: the household draws $6,000 on January 1, February 1 and March 1 ($18,000); HoldCo pays
  January's costs ($1,019.18, 31 days of $12,000 over 365) and February's ($920.55, 28 days), so it holds $40,060.27 on
  March 15.
- March 15: a corporation can't pay a dividend if it then couldn't pay its liabilities as they become due (OBCA s.
  38(3)(a)). Its costs still to come this year are $12,000 - $1,939.73 = $10,060.27; the household's later draws are
  dividends declared later, not liabilities then. So it pays $40,060.27 - $10,060.27 = $30,000.00 of the $60,000; the
  other $30,000 isn't paid or received (DIVIDENDS_NOT_PAID). The CDA covers it.
- The $30,000 pays the household's April to August. HoldCo then holds only what its costs take, so the September to
  December draws ($24,000) would leave it unable to pay them: they're refused (the draw limits), the household's 2026
  shortfall $24,000. HoldCo ends 2026 with nothing, its costs paid ($48,000 of dividends paid in all).
- 2027: HoldCo holds nothing: the $60,000 declared isn't paid (DIVIDENDS_NOT_PAID), its $12,000 of costs are short
  (CORPORATE_SHORTFALL), and the household is short the year's $72,000 less its sales tax credits on 2026's nil income
  ($411.50, the figures SalesTaxCreditModelComparisonTest checks against the law): $71,588.50.

No tax: capital dividends aren't income, and HoldCo's costs are a loss.

The payment rounds: the dividend is short at $60,000 (paid $48,000) and at $48,000 (paid $36,000), then at $36,000 (paid
$30,000), and paid in full at $30,000: settled in four rounds, within the eight.
