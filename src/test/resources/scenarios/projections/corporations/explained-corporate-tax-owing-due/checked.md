Checked by hand when added (2026-10-28).

Alex (born 1966, life expectancy 60: dies at the end of 2026) holds all of HoldCo: no business income, $100,000 in
chequing, no returns or inflation. HoldCo's last T2 left $10,000 owing, due March 31 (`taxOwingDue`, the last T2's
balance-due day).

- The trace pays the $10,000 TaxBalance on 2026-03-31. Without `taxOwingDue` it would be this year's balance-due day a
  year earlier, by this year's conditions: no small business deduction this year or last, so two months, February 28
  (tax/corporate/payments.json, ITA s. 248(1) "balance-due day"). This year's own balance-due day is 2027-02-28 (nothing
  owing). HoldCo ends 2026 with $90,000, its net assets.
- At the death the shares are deemed sold at $90,000 against no cost base: a $90,000 gain, $45,000 taxable (half,
  tax/personal/2026/federal.json), the only income. Federal 14% of 45,000 − 16,452, $3,996.72
  (tax/personal/2026/federal.json); Ontario 5.05% of 45,000 − 12,989, $1,616.56, and the health premium, 300 + 6% of the
  $9,000 over $36,000 capped at $450 (tax/personal/2026/on.json): $6,063.28 owing at year end.
- To heirs: chequing $10,000 + the shares $90,000 − $6,063.28 = $93,936.72 (the will with the chequing is under $50,000:
  no estate administration tax, tax/estate/on.json, Estate Administration Tax Act, 1998 s. 2(6.1)).

Re-checked 2026-11-07, from the Act: each year's lastYearBalanceDue is now last year's own balance-due day, the day the
projection already paid last year's balance on (the calculator takes it as the opening's taxOwingDue), where it showed
two months after last year's end, the three months of s. 248(1) "balance-due day" (d)(i) not shown without the year
before's figures. Where last year was within its limit, three months: March 31. No payment and no other figure moved.
