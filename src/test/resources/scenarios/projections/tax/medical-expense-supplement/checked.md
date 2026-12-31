Checked by hand 2026-12-11, worked from the Act before the engine ran: the refundable medical expense supplement (ITA s.
122.51, T1 line 45200) booked by the projection as line 45300 is, on Step 6 and in the refund's cash.

Alex earns a $40,000 salary in each of 2026 and 2027 (paid yearly), with no other income, no inflation and no returns,
pays $5,000 of her own medical expenses from her chequing account on January 1, 2026, and dies on December 31, 2027, the
plan's end.

- 2026 net income (line 23600): $40,000 less the enhanced CPP contribution deducted (s. 60(e), Schedule 8), 1% ×
  ($40,000 − $3,500) = $365.00: $39,635.00.
- Line 33200 (s. 118.2(1); federal.json 2026): $5,000 less the lesser of $2,890 and 3% of $39,635.00, $1,189.05:
  $3,810.95.
- The supplement (s. 122.51(2); federal.json 2026's `medicalExpenseSupplement`): Alex is 18 or over and her employment
  income, $40,000, is at least $4,478 (s. 122.51(1) "eligible individual" (c)). Line 13: 25% × $3,810.95 = $952.7375,
  $952.74; line 14, the lesser of it and $1,534: $952.74. Adjusted income (s. 122.6), no spouse: $39,635.00; over
  $33,960 by $5,675.00 (line 8); 5% of it $283.75 (line 15). Line 16: $952.74 − $283.75 = **$668.99**. No Canada workers
  benefit: adjusted net income past $27,392 + $1,665 / 15%. No provincial refundable credits (no child care).
- 2026's balance (Step 6): line 43500 less line 43700 less line 45200. The tax ($3,118.48, the personal tax
  calculator's, which its model checks) and what the pay withheld ($4,362.72, the payroll calculator's) are the
  calculators'; what this check pins is how the projection combines them: $3,118.48 − $4,362.72 − $668.99 = −$1,913.23,
  a refund (2026 `taxOwing`), the supplement in it. Without line 45200 it would be $1,244.24.
- The refund is paid on 2026's balance-due day, April 30, 2027, so it is 2027's cash: 2027 `sources.taxRefunds`
  $2,431.48 is it plus the final return's own refund on December 31, 2027 ($3,843.70 − $4,361.95 = −$518.25, no medical
  expenses and so no supplement that year), and 2027 `taxSettled` −$2,431.48.

The engine agrees.
