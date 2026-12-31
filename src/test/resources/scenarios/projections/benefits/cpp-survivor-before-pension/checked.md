Checked by hand when added (2026-10-25).

Alex (born January 15, 1972) earned above the YMPE every year from 1990 to 2018 and nothing after, and dies on December
31, 2026 at 54, before his CPP starts (at 65 by default). Sam, his spouse (54), has no CPP of her own and receives the
survivor's pension from January 2027 (no inflation or wage growth).

The survivor's pension is worked out from Alex's retirement pension on a contributory period ending with the month of
death (CPP Act s. 49(b)), the year of death's MPEA (s. 58(3.3)(b), (3.6)(b)), and drop-outs leaving at least 36 months
(s. 48(2)(a)):

- Contributory period: February 1990 (the month after 18) to December 2026, 443 months: 347 at the YMPE (11 in 1990, 12
  in each of 1991-2018) and 96 with none (2019-2026). The 17% drop-out (`cpp/retirement-pension.json`), rounded up, is
  76 months, all of them without earnings: 347 / 367 = 0.945504 of the YMPE.
- MPEA 2026: (64,900 + 66,600 + 68,500 + 71,300 + 74,600) / 5 = $69,180 (the YMPEs: `cpp/ympe-history.json`, CPP Act s.
  18). Base pension 25% (s. 46(1)(a), `cpp/retirement-pension.json`) × $69,180 × 0.945504 / 12 = $1,362.71 a month; no
  additional parts (no earnings from 2019).
- Sam is under 65 (s. 58; `cpp/retirement-pension.json`, ESDC's 2026 monthly amounts): the flat rate $238.17 + 37.5% ×
  $1,362.71 = $749.19 a month, $8,990.28 in 2027, beside the $2,500 death benefit (s. 57).

Before, the pension at 65 was used: a contributory period to January 2037 (564 months, 468 after the drop-out, 0.741453
of the YMPE) and the MPEA of 2037.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p2.nominal.cpp.survivor`
8990.28 -> 9232.92.
