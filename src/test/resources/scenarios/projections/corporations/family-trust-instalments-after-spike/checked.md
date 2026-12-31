# A trust's instalments after a spike year, by its method (s. 156(1), 161(4.01))

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1970, dies December 31, 2026) is the only
beneficiary of two family trusts created January 1, 2020, each holding $1,000,000 of investments at a $1,000,000 cost at
the plan's start, earning 5% a year, all of it interest, reinvested, each keeping everything (KEEP). Each one's 2025 T3
was a spike year, total tax payable (line 50) $40,000 (a deemed disposition's, say), its instalment bases Part I $24,660
and Ontario $15,340; its 2024's $5,000, $3,080 and $1,920 (`opening.instalmentBases`, `instalmentBasesYearBefore`). Each
tax's day amount is worked on its own base and added (s. 156(1); Taxation Act, 2007 s. 115(1), (3); reworked 2026-12-11
for the bases): a quarter of 2024's, $770.00 + $480.00 = $1,250.00; a quarter of 2025's, $6,165.00 + $3,835.00 =
$10,000.00; half of what 2025's exceeds half of 2024's by, ($24,660 − $1,540) / 2 = $11,560.00 + ($15,340 − $960) / 2 =
$7,190.00, $18,750.00: the totals' figures below, both taxes' excesses being above nil. The family trust pays by the
default method (AUTO), the quarterly trust every quarter (QUARTERLY). Inflation nil, Ontario. ITA s. 104(2), 122(1)(a),
156(1), 156.1(1), (2), (4), 161(4.01), 248(1) "balance-due day"; Reg. 5300; Taxation Act, 2007 s. 7.1(1); Interpretation
Act s. 26; read in src/test/resources/law/. The plan grows investments daily between dates at (1+r)^(days/365)
(docs/model/conventions.md).

## The law

- A trust is an individual (s. 104(2)): s. 156(1) asks it for instalments, (b)'s no-calculation option or (a)(ii)'s
  prior-year option, s. 161(4.01) charging no interest on whichever asks least by each day (or on CRA's reminders, (d)).
  s. 156.1(2)(b) doesn't except 2026: 2025's net tax owing (its tax payable: none is withheld) is over $3,000, and
  2026's own is too (below). Its instalment base (Reg. 5300) is its tax payable.
- The default (AUTO) pays CRA's reminders, the no-calculation option: March and June a quarter of 2024's $5,000, $1,250
  each; September and December half of ($40,000 - $5,000/2), $18,750 each: the spike's half twice.
- QUARTERLY pays the prior-year option: a quarter of 2025's $40,000, $10,000 each day.
- The days: March 15, 2026 is a Sunday, so March 16 (Interpretation Act s. 26); June 15, September 15, December 15.
  Growth between: January 1 to March 16, 74 days; to June 15, 91; to September 15, 92; to December 15, 91; to January 1,
  17 (365 in all). Either way $40,000 is paid out of its investments; the year's own tax is far less, so the difference
  comes back as a refund on its balance-due day, March 31, 2027, after the plan.

## 2026, the family trust (AUTO)

- $1,000,000 x 1.05^(74/365), less $1,250; x 1.05^(91/365), less $1,250; x 1.05^(92/365), less $18,750; x 1.05^(91/365),
  less $18,750; x 1.05^(17/365): $1,009,601.25 at the year's end (1,009,601.2454...), the year's interest $49,601.25.
- T3: $49,601.25 at the top rate: federal 33% $16,368.41 (16,368.4125), Ontario 20.53% $10,183.14 (10,183.1366...);
  minimum tax 20.5% under the federal: $26,551.55. Instalments (line 51) $40,000.00: a refund of $13,448.45.

## 2026, the quarterly trust (QUARTERLY)

- $1,000,000 x 1.05^(74/365), less $10,000; and so on, $10,000 each day: $1,009,164.24 at the year's end
  (1,009,164.2393...), the year's interest $49,164.24.
- T3: $49,164.24 at the top rate: federal $16,224.20 (16,224.199...), Ontario $10,093.42 (10,093.418...): $26,317.62.
  Instalments (line 51) $40,000.00: a refund of $13,682.38.

## At Alex's death, December 31, 2026

- The heirs' figures count each trust's investments and the refund it's owed: $1,009,601.25 + $13,448.45 = $1,023,049.70
  and $1,009,164.24 + $13,682.38 = $1,022,846.62; in all $2,045,896.31, the investments summed unrounded
  (2,045,896.3148...; the engine gave .31 where this check first added the rounded figures, .32).
