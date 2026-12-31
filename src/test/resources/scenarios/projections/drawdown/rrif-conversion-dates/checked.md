# RRIF conversions at a date, another account's conversion and a retirement past the deadline

Checked by hand: Alex, born 1961-06-15, three RRSPs ($100,000, $50,000, $20,000), no returns, no inflation, no spending
(chequing pays the tax), retiring 2034-06-30 and dying at the end of 2035.

- **Conversion dates** (December 31 of the rule's year, ITA s. 146(2)(b.4)): `rrsp-a` (DATE 2027-07-01) and `rrsp-b`
  (CONVERSION following `rrsp-a`) convert on `2027-12-31` (RRIFs from 2028); `rrsp-c` (retirement 2034) is held to
  `2032-12-31` (age 71 deadline), emitting `CONVERSION_AT_DEADLINE` (RRIF from 2033).
- **Minimums** (ITA s. 146.3(1), Reg. 7308(4), rounded up to the cent):
  - 2028 to 2032 (from age 66 on January 1): `rrsp-a` $100,000 / 24 = $4,166.67, `rrsp-b` $50,000 / 24 = $2,083.34.
  - 2033 (age 71, 5.28%): `rrsp-a` $4,180.00, `rrsp-b` $2,090.00, `rrsp-c` $20,000 × 5.28% = $1,056.00.
  - 2034 (age 72, 5.40%): `rrsp-a` $4,049.28, `rrsp-b` $2,024.64, `rrsp-c` $1,022.98.
  - 2035 (age 73, 5.53%): `rrsp-a` $3,922.84, `rrsp-b` $1,961.42, `rrsp-c` $991.04.
- **Probate return due date** (O. Reg. 310/14 s. 3(1), Legislation Act, 2006 s. 89(2)): 180 days after the certificate
  falls on the weekend, rolling to Monday, June 30, 2036 (`2036-06-30`).
