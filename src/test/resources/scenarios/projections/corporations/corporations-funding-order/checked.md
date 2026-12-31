Checked by hand (2026-11-01), a corporation's funding chain with a minimum balance and a shortfall (docs/model/
corporations.md: the cash-flow account, its other cash accounts in the order listed, then its investments, minimum
balances last; what nothing funds is a shortfall, left unpaid, with a warning).

HoldCo holds $5,000 in chequing (its cash-flow account, a $2,000 minimum), $4,000 in savings and a $10,000 fund costing
$5,000, nothing growing. It pays a $15,000 office renovation on March 1 and $5,000 of equipment on September 1
(household expenses it pays, non-deductible). Alex dies at the end of 2026.

- March 1, $15,000: chequing above its minimum $3,000, savings $4,000, then $8,000 of the fund (a $4,000 gain).
- September 1, $5,000: the fund's last $2,000 (a $1,000 gain), then chequing's $2,000 minimum; $1,000 is left unpaid, a
  CORPORATE_SHORTFALL warning of $1,000, the year not funded. Chequing's deposits $14,000, withdrawals $19,000.
- The gains, $5,000, half taxable: $2,500 at 38% less 10% plus 10⅔% federal and 11.5% Ontario (50⅙%), $1,254.17, due
  February 28, 2027.
