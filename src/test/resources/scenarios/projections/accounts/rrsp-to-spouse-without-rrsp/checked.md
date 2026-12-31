Checked by hand when added (2026-10-25).

Alex (66, retired, no income) dies at the end of 2026 with a $100,000 RRSP; Sam (50, no income, no RRSP in the plan)
survives the year. No returns or inflation.

- With no RRSP to roll it into, the balance is paid to Sam as a refund of premiums: Sam's income (s. 146(1), 56(1)(h)),
  and Alex's final-return amount under s. 146(8.8) is reduced by it (s. 146(8.9)), to nothing. Alex's final return has
  no income; Sam's has $100,000 of RRSP income (NO_ROLLOVER_ACCOUNT says so).
- Sam's federal tax (tax/personal/2026/federal.json): 14% × $58,523 + 20.5% × $41,477 = $16,696.01, less 14% × ($16,452
  basic + $16,452 spouse, for Alex + $9,208 Alex's unused age amount, s. 118.8) = $5,895.68: $10,800.33.
- Ontario (tax/personal/2026/on.json): 5.05% × $53,891 + 9.15% × $46,109 = $6,940.47, less 5.05% × ($12,989 + $11,029
  spouse + $6,342 age) = $1,533.18: $5,407.29 (under the surtax's $5,818); the health premium $750. Total $16,957.62.
