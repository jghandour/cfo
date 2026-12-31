Checked by hand (2026-10-29), a dividend income after retirement: Alex, retired January 1, 2026, gets $10,000 of
eligible dividends a year from outside the plan from July 1, 2026, with no end, and a $50,000 salary from March 1, 2026,
with no end; no other income, nothing in chequing; dies December 31, 2027. No inflation; 2027 reads 2026's files
(`tax/personal/2026/`, `benefits/credit/2026/`) and `benefits/payment-dates/`'s 2026 dates a year on.

- The dividend has nothing to do with retiring: with no end it pays while Alex lives, July 1 of 2026 and of 2027
  (before, it ended the day before retirement, so it paid nothing and said nothing). The salary ends the day before
  retirement, before it starts: it pays nothing, and INCOME_NEVER_PAID (2026, the year it starts) says so; an income
  dated before the plan (a record of earlier pay) isn't warned of.
- Each year's tax on $10,000 × 1.38 = $13,800 of taxable dividends: federal (`tax/personal/2026/federal.json`) 14% ×
  $13,800 = $1,932 less $2,303.28 (basic personal amount) and the dividend tax credit 15.0198% × $13,800 = $2,072.73;
  Ontario (`on.json`) 5.05% × $13,800 = $696.90 less $655.94 and 10% × $13,800 = $1,380: nil, and no health premium
  under $20,000. The dividend tax credits, $3,452.73.
- 2027's credits on 2026's $13,800 (`benefits/credit/2026/federal.json` and `on.json`): the groceries benefit $445 + the
  single supplement 2% × ($13,800 − $11,564) = $44.72, $489.72 a year, $122.43 a quarter, July's and October's: $244.86;
  Ontario's sales tax credit $378 (under its $29,047 threshold), under $500 so paid at once. Chequing closes at
  $10,000 + $10,000 + $622.86 = $20,622.86, the estate, under probate's $50,000 (`tax/estate/on.json`).
