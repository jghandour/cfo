Checked by hand 2026-11-09: the Canada workers benefit's advance payments (ITA s. 122.72, T1 line 41500) in the
projection.

Alex earns a $20,000 salary in each of 2026, 2027 and 2028, with no other income, no inflation and no returns, and dies
on December 31, 2028, the plan's end. What's withheld from the pay is the year's tax, so each year's return refunds the
benefit and nets its advances.

- The benefit (s. 122.7(2), federal.json 2026; 2027 and 2028 the same, with no inflation): working income $20,000, A the
  lesser of $1,665 and 27% × ($20,000 − $3,000) = $4,590: $1,665; adjusted net income $19,835 ($20,000 less the enhanced
  CPP, 1% × $16,500) under $27,392, so B nil: $1,665 each year.
- 2026: no advances (the 2025 return is before the plan). The return refunds $1,665, paid April 30, 2027.
- 2027: a sixth of 2026's $1,665, $277.50, deemed paid in each of July and October 2027 and January 2028 (s. 122.72(1),
  (4); each at least $33, so not paid as one, s. 122.72(2), (3)), paid on CRA's dates (July 10, October 9, January 12;
  2026's, the latest published). The return adds the $832.50 back (line 41500) against its $1,665: a refund of $832.50
  (taxOwing), paid April 30, 2028. Refunded in 2027: $1,665 + $555 = $2,220 (sources.taxRefunds).
- 2028, the plan's last year: the advances on 2027's $1,665, $277.50 in July and October 2028, and January 2029's after
  the plan, left out of line 41500 with its cash: $555. The final return refunds $1,665 − $555 = $1,110 on December 31
  (Alex dies after June 30, so s. 122.72(5)(a) doesn't stop them). Settled in 2028: $832.50 + $1,110 = $1,942.50
  (taxSettled −1,942.50); refunded $1,942.50 + January's $277.50 + $555 = $2,775.

The engine agrees.

2026-11-09: the last year's line 41500 is the form's whole figure. By s. 122.72(1) and (4), January 2029's advance is
paid on account of 2028's tax, so RC210 and the return put all three on 2028's line 41500: $832.50, not $555. The
January advance comes after the plan, so the plan never sees its cash. The balance settled on December 31 nets it, and
the year reports it as workersBenefitAdvanceAfterPlan, $277.50. The final return's balance, less the $277.50, refunds
the same $1,110: $1,665 − $832.50 + $277.50. No cash or net worth moved.
