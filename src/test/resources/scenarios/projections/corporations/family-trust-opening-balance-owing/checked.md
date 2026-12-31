# A family trust's last T3 balance owing at the start, paid on its balance-due day

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1970, dies December 31, 2026) is the only
beneficiary of a family trust created January 1, 2020, holding $1,000,000 of investments at a $1,000,000 cost at the
plan's start, earning 5% a year, all of it interest, reinvested. Its allocation keeps everything (KEEP). Its 2025 T3
(line 78) leaves $10,000 owing (`opening.balanceOwing`); its total tax payable for 2025 and 2024 is left out, nil, so no
instalments are asked (s. 156.1(2)(b)). Inflation nil, Ontario. ITA s. 104(2), 122(1)(a), 156.1(2)(b), 248(1)
"balance-due day" (a)(ii); Taxation Act, 2007 s. 7.1(1); read in src/test/resources/law/. The plan grows investments
daily between dates at (1+r)^(days/365) (docs/model/conventions.md).

## The law

- The 2025 balance is due 90 days after December 31, 2025: March 31, 2026 (31 + 28 + 31 = 90 days into 2026).
- Paid out of the investments then: January 1 to March 31 is 89 days; to January 1, 2027, 276 more (365 in all).

## 2026

- $1,000,000 x 1.05^(89/365) - $10,000 = $1,001,967.83; x 1.05^(276/365) = $1,039,624.18 at the year's end. The year's
  interest is $1,039,624.18 - $1,000,000 + $10,000 = $49,624.18.
- T3: $49,624.18 at the top rate: federal 33% $16,375.98 and Ontario 20.53% $10,187.84: $26,563.82, due March 31, 2027,
  after the plan; no instalments.
- At Alex's death, the heirs' figures count the trust's investments less the tax it still owes: $1,039,624.1761 -
  $26,563.82 = $1,013,060.36 (the investments unrounded, as the plan holds them).
