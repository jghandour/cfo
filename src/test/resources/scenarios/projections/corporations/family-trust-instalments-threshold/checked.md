# A trust's instalments that would take its year under the threshold (s. 156.1(2)(b))

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1970, dies December 31, 2026) is the only
beneficiary of a family trust created January 1, 2020, holding $113,100 of investments at a $113,100 cost at the plan's
start, earning 5% a year, all of it interest, reinvested. Its allocation keeps everything (KEEP). Its 2025 and 2024 T3s'
total tax payable (line 50) were $6,000 each, their instalment bases Part I $3,700 and Ontario $2,300 each
(`opening.instalmentBases`, `instalmentBasesYearBefore`); each tax's day amount is worked on its own base and added (s.
156(1); Taxation Act, 2007 s. 115(1), (3); reworked 2026-12-11 for the bases): a quarter, $925.00 + $575.00 = $1,500.00;
half of what last year's exceeds half the year before's by, ($3,700 − $1,850) / 2 = $925.00 + ($2,300 − $1,150) / 2 =
$575.00, $1,500.00: the totals' figures below; it pays by the default method (AUTO). Inflation nil, Ontario. ITA s.
104(2), 122(1)(a), 156(1), 156.1(1), (2), (4), 248(1) "balance-due day"; Reg. 5300; Taxation Act, 2007 s. 7.1(1);
Interpretation Act s. 26; read in src/test/resources/law/. The plan grows investments daily between dates at
(1+r)^(days/365) (docs/model/conventions.md).

## The law

- A trust is an individual (s. 104(2)): s. 156(1) asks it for instalments unless s. 156.1(2)(b) excepts it, its net tax
  owing (its T3 tax: none is withheld) for the year, or for each of the two years before, $3,000 or less. The two years
  before are over. CRA's reminders (the no-calculation option, s. 156(1)(b)) would ask $1,500 on March 16 (March 15 a
  Sunday, Interpretation Act s. 26), June 15, September 15 and December 15: a quarter of 2024's $6,000, and half of
  ($6,000 - $3,000).
- Whether 2026's own is over decides it. Paid out of its investments, those instalments lower what they earn, and with
  it the T3, under the threshold: then (b) excepts the year, and nothing was required. Not paid, the year is over it.
  The plan takes the year as (b) reads it with the instalments paid (docs/model/trusts.md): under, so it pays none.

## 2026

- Without instalments: interest $5,655.00 ($113,100 x 5%); T3 at the top rate, federal 33% $1,866.15, Ontario 20.53%
  $1,160.97 (1,160.9715); minimum tax 20.5%, $1,159.28, under the federal: $3,027.12, over $3,000.
- With them: $113,100 x 1.05^(74/365), less $1,500; x 1.05^(91/365), less $1,500; x 1.05^(92/365), less $1,500; x
  1.05^(91/365), less $1,500; x 1.05^(17/365): $112,629.64 (112,629.6358...), interest $5,529.64; T3 federal $1,824.78
  (1,824.7798...), Ontario $1,135.23 (1,135.2342...): $2,960.01, $3,000 or less, so s. 156.1(2)(b) excepts the year.
- So no instalments (line 51 nil): the T3 is $3,027.12 on $5,655.00, the investments $118,755.00 at the year's end, the
  tax due March 31, 2027, after the plan.
- At Alex's death, December 31, 2026: the heirs' figures count the trust's investments less the tax it still owes,
  $118,755.00 - $3,027.12 = $115,727.88.
