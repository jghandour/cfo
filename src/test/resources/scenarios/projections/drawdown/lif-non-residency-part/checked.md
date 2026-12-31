Checked by hand: Alex (born January 1, 1970, retired, alone, dying at the end of 2032) holds a federally regulated LIRA
of $40,000 and $10,000 in chequing; no returns, no inflation. Alex left Canada on June 30, 2025 and ceased to reside
there (a `CEASED_TO_RESIDE` period abroad, open), unlocks on non-residency (`unlockOnNonResidency`) and has the plan
take $10,000 a year (`nonResidencyWithdrawal`).

- Pension Benefits Standards Regulations s. 20(1)(e): a holder who has ceased to be a resident of Canada for at least
  two years may withdraw any amount from that plan (`locked-in/federal.json` `nonResidencyAllowsPart: true`).
- January 1, 2026 and January 1, 2027 are less than 24 months after June 30, 2025 (6 and 18 months): $0 withdrawn.
- January 1, 2028 is 30 months after: $10,000 is withdrawn, taxable, withheld at 20% (over $5,000 and not over $15,000;
  Income Tax Regulations s. 103(4)): $2,000 withheld, $8,000 into chequing; the LIRA closes at $30,000, `unlocked`
  $10,000.
- 2029, 2030 and 2031 the same: the LIRA closes at $20,000, $10,000 and nil.
- 2032: nothing is left ($0 withdrawn).
