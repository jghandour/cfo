# A family trust's last T3 refund due at the start, received on its balance-due day

Worked from the law before the engine ran (2026-11-11). family-trust-opening-balance-owing with its 2025 T3's line 78 a
$10,000 refund (`opening.balanceOwing` -$10,000; T3 line 78: "If the result is negative, you have a refund"): Alex (born
January 1, 1970, dies December 31, 2026) the only beneficiary of a family trust created January 1, 2020, holding
$1,000,000 of investments at a $1,000,000 cost at the plan's start, earning 5% a year, all of it interest, reinvested,
keeping everything (KEEP); its total tax payable for 2025 and 2024 left out, nil, so no instalments are asked (s.
156.1(2)(b)). Inflation nil, Ontario. ITA s. 104(2), 122(1)(a), 156.1(2)(b), 248(1) "balance-due day" (a)(ii); Taxation
Act, 2007 s. 7.1(1); read in src/test/resources/law/. The plan grows investments daily between dates at (1+r)^(days/365)
(docs/model/conventions.md); a refund is settled on the day a balance owing would be paid, as a taxpayer's opening
refund is.

## The law

- The 2025 balance is settled 90 days after December 31, 2025: March 31, 2026. A refund of tax is no income of the trust
  (the tax wasn't deductible).
- Put into the investments then: January 1 to March 31 is 89 days; to January 1, 2027, 276 more (365 in all).

## 2026

- $1,000,000 x 1.05^(89/365) + $10,000 = $1,021,967.83; x 1.05^(276/365) = $1,060,375.82 at the year's end. The year's
  interest is $1,060,375.82 - $1,000,000 - $10,000 = $50,375.82.
- T3: $50,375.82 at the top rate: federal 33% $16,624.02 and Ontario 20.53% $10,342.16: $26,966.18, due March 31, 2027,
  after the plan; no instalments.
- At Alex's death, the heirs' figures count the trust's investments less the tax it still owes: $1,060,375.82 -
  $26,966.18 = $1,033,409.64.
