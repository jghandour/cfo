---
title: "How a corporation is taxed"
order: 22
---

A Canadian-controlled private corporation pays tax in parts, and keeps running balances (notional accounts) that decide
what its dividends cost the shareholders. The rates below are 2026's; the engine uses each year's reference data.

### The parts

- **Part I** is tax on taxable income, by kind. Active business income up to the business limit
  ({ref   tax/corporate/{year}/federal.json:businessLimit as=dollars}, shared by associated corporations) pays the small
  business rate ({source "38% less the 10% abatement and the 19% small business deduction": 9%} federal;
  {ref   tax/corporate/{year}/on.json:smallBusinessRate[0].rate as=percent} in Ontario,
  {ref   tax/corporate/{year}/on.json:smallBusinessRate[1].rate as=percent} from July 2026); above it, the general rate
  ({source "38% less the 10% abatement and the 13% general rate reduction": 15%} federal,
  {ref   tax/corporate/{year}/on.json:generalRate as=percent} Ontario). The federal limit shrinks by
  {ref   tax/corporate/{year}/federal.json:businessLimitGrinds.passiveIncome.reductionFactor as=dollars} for each
  {source "per   dollar": $1} of passive income over
  {ref tax/corporate/{year}/federal.json:businessLimitGrinds.passiveIncome.threshold   as=dollars} the year before.
  Investment income (interest, foreign and rental income, half of capital gains) pays about
  {source "Part I on investment income: 38% less the 10% abatement, plus 10⅔% and Ontario 11.5%": 50%}, of which
  {ref   tax/corporate/{year}/federal.json:investmentIncome.refundableRate as=percent} is *refundable*: it goes into the
  non-eligible RDTOH and comes back when the corporation pays dividends. Foreign tax withheld is credited against that
  income's tax; what the credit can't use (in a loss year, all of it) is deducted from the income instead. The results
  show it by the return's lines: federally {ref tax/corporate/{year}/federal.json:partI.rate as=percent} less the
  {ref   tax/corporate/{year}/federal.json:partI.abatementRate as=percent} abatement, the
  {ref   tax/corporate/{year}/federal.json:partI.smallBusinessDeductionRate as=percent} small business deduction and the
  {ref   tax/corporate/{year}/federal.json:partI.generalReductionRate as=percent} general rate reduction, plus the
  {ref   tax/corporate/{year}/federal.json:partI.additionalRefundableTaxRate as=percent} on investment income; in
  Ontario {ref   tax/corporate/{year}/on.json:generalRate as=percent} less its small business deduction.
- **Part IV** is tax on Canadian dividends received: {ref tax/corporate/{year}/federal.json:partIVTaxRate as=percent} of
  portfolio dividends, and from a connected corporation (one it controls or owns more than {source "ITA s. 186(4)": 10%}
  of) its share of the payer's dividend refund. It's all refundable, into the RDTOH of the dividend's kind.
- **The dividend refund** is {ref tax/corporate/{year}/federal.json:dividendRefundRate as=percent} of the taxable
  dividends paid, while the RDTOH lasts: eligible dividends draw on the eligible RDTOH; non-eligible on the non-eligible
  first, then the eligible.
- **Losses**: a year whose losses exceed its other income has a non-capital loss; net capital losses come off taxable
  gains. Each is first carried back to the three years before (Schedule 4), where it gives back tax (owed to the
  corporation with the year's balance), then forward against later years.

### The notional accounts

- **GRIP** (general rate income pool): how much it can pay as eligible dividends. It grows by
  {ref   tax/corporate/{year}/federal.json:grip.generalRateIncomeShare as=percent} of income taxed at the general rate
  and by eligible dividends received, and shrinks by eligible dividends paid, the year after they're paid (as Schedule
  53 has it). Paying more than the GRIP at the year end triggers Part III.1 tax
  ({ref   tax/corporate/{year}/federal.json:partIII1TaxRate as=percent} of the excess) unless it elects to treat the
  excess as non-eligible (s. 185.1(2)), which the plan does for the dividends it declares, with a warning. A loss
  carried back to an earlier year takes {ref tax/corporate/{year}/federal.json:grip.generalRateIncomeShare as=percent}
  of the general-rate income it cancels off GRIP in the loss year, which can leave it below zero until new income makes
  it up; the loss year's eligible dividends are tested against GRIP after that, the earlier years' stay as filed.
- **Eligible RDTOH**: Part IV tax on eligible dividends received, refunded on any taxable dividend.
- **Non-eligible RDTOH**: refundable Part I tax and Part IV tax on non-eligible dividends received, refunded only on
  non-eligible dividends, so a corporation with investment income pays some to get it back. Its refundable Part I is
  {ref tax/corporate/{year}/federal.json:investmentIncome.refundableRate as=percent} of investment income less the
  foreign tax credit above {source "ITA s. 129(4), non-business income tax": 8%} of foreign income, at most
  {ref   tax/corporate/{year}/federal.json:investmentIncome.refundableRate as=percent} of taxable income above the small
  business income, and at most the Part I tax (s. 129(4)).
- A loss carried back reassesses the years it goes to, and what that takes off each RDTOH (the refundable Part I tax
  those years no longer add to it, s. 129(4)) is shown under the loss year's closing: the return's closing stands as
  filed, and next year opens without it. A corporation whose dividends' payer carried a loss back has its Part IV on
  them reworked the same way (shown as added where it adds).
- **CDA** (capital dividend account): what it can pay tax-free as capital dividends: the untaxed half of gains less the
  undeductible half of losses, counted over its whole life and only above zero (a loss takes off no more than its gains
  put in, and gains after a larger loss first make it up), capital dividends received, and life insurance proceeds above
  the policies' cost bases, counted the same way over its whole life. Its **gains part** is that first piece as Schedule
  89 shows it; left empty, the whole CDA is taken to be gains. Its **life insurance part** is the last, negative while
  the cost bases are larger; left empty, nil. Paying more triggers Part III tax
  ({ref   tax/corporate/{year}/federal.json:partIIITaxRate as=percent} of the excess, s. 184(2)) unless it elects to
  treat the excess as a taxable dividend (s. 184(3)), which the plan does for a dividend it declares or pays out of its
  CDA; one past the CDA only as first filed pays it.
- **LRIP** (low rate income pool) is GRIP's counterpart for a corporation that isn't a CCPC; the plan models CCPCs only,
  so it isn't tracked.

Which dividends to pay follows from these balances: capital while there's CDA, eligible while there's GRIP, and enough
of each kind to recover the RDTOH. The [Corporate tax](../corporate/corporate.md) calculator shows each part's sources
and the dividends that would recover what's left.
