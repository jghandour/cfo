# A family trust's first instalments from its last two T3s (s. 156(1))

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1970, dies December 31, 2026) is the only
beneficiary of a family trust created January 1, 2020, holding $1,000,000 of investments at a $1,000,000 cost at the
plan's start, earning 5% a year, all of it interest, reinvested. Its allocation keeps everything (KEEP). Its 2025 T3's
total tax payable (line 50) was $6,000, its instalment bases Part I $3,700 and Ontario $2,300; its 2024's $4,000, $2,460
and $1,540 (`opening.instalmentBases`, `instalmentBasesYearBefore`). Each tax's day amount is worked on its own base and
added (s. 156(1); Taxation Act, 2007 s. 115(1), (3); reworked 2026-12-11 for the bases): a quarter of 2024's, $615.00 +
$385.00 = $1,000.00; a quarter of 2025's, $925.00 + $575.00 = $1,500.00; half of what 2025's exceeds half of 2024's by,
($3,700 − $1,230) / 2 = $1,235.00 + ($2,300 − $770) / 2 = $765.00, $2,000.00: the totals' figures below, both taxes'
excesses being above nil. Inflation nil, Ontario. ITA s. 104(2), 122(1)(a), 156(1), 156.1(1), (2), (4), 248(1)
"balance-due day"; Reg. 5300; Taxation Act, 2007 s. 7.1(1); Interpretation Act s. 26; read in src/test/resources/law/.
The plan grows investments daily between dates at (1+r)^(days/365) (docs/model/conventions.md).

## The law

- A trust is an individual (s. 104(2)), so s. 156(1) asks it for instalments unless s. 156.1(2)(b) excepts it: its net
  tax owing for 2026, or for each of 2025 and 2024, $3,000 or less. No tax is withheld from it: its net tax owing and
  instalment base (Reg. 5300) are its T3's tax payable. 2025's $6,000 is over, and 2026's own is over (below), so 2026
  asks them; by default the plan pays the no-calculation option (s. 156(1)(b)), as CRA's reminders ask: March and June a
  quarter of 2024's $4,000, $1,000 each; September and December half of ($6,000 - $4,000/2), $2,000 each.
- The days: March 15, 2026 is a Sunday, so March 16 (Interpretation Act s. 26); June 15, September 15, December 15.

## 2026

- Paid out of the investments: $1,000 on March 16 and June 15, $2,000 on September 15 and December 15. Growth between:
  January 1 to March 16, 74 days; to June 15, 91; to September 15, 92; to December 15, 91; to January 1, 17 (365 in
  all). $1,000,000 x 1.05^(74/365), less $1,000; x 1.05^(91/365), less $1,000; x 1.05^(92/365), less $2,000; x
  1.05^(91/365), less $2,000; x 1.05^(17/365): $1,043,899.61 at the year's end (1,043,899.6077...), the year's interest
  $49,899.61.
- Without the instalments its interest would be $50,000 and its tax $26,765.00: over $3,000, so they're due.
- T3: $49,899.61 at the top rate: federal 33% $16,466.87 (16,466.871...), Ontario 20.53% $10,244.39 (10,244.389...);
  minimum tax 20.5% under the federal: $26,711.26. Instalments (line 51) $6,000.00; the balance, $20,711.26, is due
  March 31, 2027, after the plan.
- At Alex's death, December 31, 2026: the heirs' figures count the trust's investments less the tax it still owes,
  $1,043,899.61 - $20,711.26 = $1,023,188.35.
