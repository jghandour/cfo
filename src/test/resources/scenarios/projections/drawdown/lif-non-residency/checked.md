Checked by hand: Alex (born January 1, 1970, retired, alone) holds an Ontario LIRA of $40,000 and $10,000 in chequing;
no returns, no inflation. Alex left Canada on June 30, 2025 and ceased to reside there (a `CEASED_TO_RESIDE` period
abroad, open), and unlocks on non-residency (`unlockOnNonResidency`).

- Reg. 909 Schedule 3 s. 7(1): the owner may withdraw all the money in the account if a non-resident of Canada and at
  least 24 months have elapsed after departure (`locked-in/on.json` `nonResidencyMonths: 24`); a withdrawal, not a
  transfer to an RRSP.
- January 1, 2026 and January 1, 2027 are less than 24 months after June 30, 2025: nothing unlocks ($0 withdrawals, LIRA
  stays $40,000).
- January 1, 2028 is 30 months after: all $40,000 is withdrawn, taxable, withheld as a lump sum over $15,000 at 30%
  ($12,000 withheld, $28,000 into chequing); the account's `unlocked` is $40,000 and its closing nil.
