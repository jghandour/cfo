---
title: "Passive income"
order: 2
operations:
  - corporate-tax-passive-income
  - corporate-tax-passive-income-years
---

The **Passive Income** page under **Calculators** shows how much investment income your corporations can earn in a year
before the next year's small business limit shrinks
({ref tax/corporate/{year}/federal.json:businessLimitGrinds.passiveIncome.reductionFactor as=dollars} of limit for each
{source "per dollar": $1} over
{ref tax/corporate/{year}/federal.json:businessLimitGrinds.passiveIncome.threshold as=dollars}, gone at
{source "$50,000 plus $500,000 ÷ 5": $150,000}), and what it costs: business income moved from the small business rate
to the general rate. Enter next year's active business income for the whole group, this year's investment income outside
the portfolio as the [Corporate tax](../corporate/corporate.md) calculator takes it (interest, rents, dividends, gains
and their expenses), and the portfolio as one holding (its value and yields; only realized gains count): it shows the
balance where the grind starts and ends, taking the portfolio's passive income as in proportion to its balance. The
law's figures are the corporate tax calculator's, on the return's lines: this year's adjusted aggregate investment
income (Schedule 7 line 745) and next year's business limit, its reduction and what's left (T2 lines 410 to 426). Each
level is next year's return at that passive income; the cost, the levels and the balances are the page's own planning
figures. Not covered: the group's corporations one by one, and the tax on the investment income itself. The group's
taxable capital over {ref tax/corporate/{year}/federal.json:businessLimitGrinds.taxableCapital.from as=dollars-million}
shrinks the limit too. Choose the shareholder's other income (the personal tax bands where and when the dividends are
paid, under 65) to see the cost once the business income is paid out as dividends: the extra corporate tax, less the
personal tax on the smaller dividends, less what the added GRIP saves by paying them as eligible dividends. Where the
province doesn't apply the grind (Ontario), the shifted income pays only the federal general rate more, so at a high
income the grind can come out ahead once paid out. Ways to stay under: unrealized growth (it doesn't count), deferring
gains, holding growth assets, corporate-owned life insurance, or an IPP.

## Fields

- `PassiveIncomePlanner.PassiveIncomeRequest.year`: The year the passive income is earned; the grind applies to the
  following year. Left out, the current year.
- `PassiveIncomePlanner.PassiveIncomeRequest.activeBusinessIncome`: Next year's active business income for the whole
  group, the income the small business limit is shared out of; the planner works what it costs as the limit shrinks.
- `PassiveIncomePlanner.PassiveIncomeRequest.taxableCapital`: The group's taxable capital employed in Canada this year,
  which grinds the limit too. Left out, none.
- `PassiveIncomePlanner.PassiveIncomeRequest.province`: The province whose corporate tax on the shifted business income
  is added to the federal; left out, the default province.
- `PassiveIncomePlanner.PassiveIncomeRequest.Portfolio.balance`: The portfolio's value, held as one holding: its yields,
  only realized gains counting, make its adjusted aggregate investment income in proportion to it.
- `PassiveIncomePlanner.PassiveIncomeRequest.ShareholderRates.eligibleDividendRate`: The shareholder's marginal rate on
  eligible dividends (the personal tax bands'), negative where the credit lowers the tax on their other income.
- `PassiveIncomePlanner.PassiveIncomeRequest.ShareholderRates.nonEligibleDividendRate`: The shareholder's marginal rate
  on dividends other than eligible, as eligibleDividendRate.
