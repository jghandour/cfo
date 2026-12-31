Checked by hand when added (2026-10-30).

corporate-funding-drawn-short without the running costs: HoldCo holds $50,000 of cash, an opening CDA of $100,000 and
$10,000 of last year's tax still owing (its opening `taxOwing`), and Alex draws on it for $50,000 of spending on
January 1. No returns or inflation; Alex dies in 2027.

- 2026: what HoldCo can pay as the year starts is its net assets, $50,000 less the $10,000 it owes: $40,000 of capital
  dividends (within the CDA, tax-free), its last year's balance of $10,000 paid (`lastYearBalance`, `taxPaid`) and its
  cash spent; the household is $10,000 short. HoldCo's CDA closes at $60,000.
- 2027: HoldCo holds nothing: the household is short the whole $50,000; Alex has $600.50 of sales tax credits (on 2026's
  nil income, as corporate-funding-drawn-short).

Before, the first year's capacity was the $50,000 the accounts held, gross of the tax owing, and the year's draws were
capped at $40,000 only once a round found HoldCo short of its tax (DrawLimits): the same result, one round later.
