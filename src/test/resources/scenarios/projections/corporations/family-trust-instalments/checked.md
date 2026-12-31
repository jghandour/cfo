# A family trust keeping its income: its instalments (s. 156(1))

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1970, dies December 31, 2027) is the only
beneficiary of a family trust created January 1, 2026, holding $1,000,000 of investments at a $1,000,000 cost, earning
5% a year, all of it interest, reinvested. Its allocation keeps everything (KEEP). Inflation nil, Ontario. ITA s.
104(2), 122(1)(a), 156(1), 156.1(1), (2), (4), 248(1) "balance-due day"; Reg. 5300; Taxation Act, 2007 s. 7.1(1); read
in src/test/resources/law/. The plan grows investments daily between dates at (1+r)^(days/365)
(docs/model/conventions.md).

## The law

- A trust is an individual (s. 104(2)), so s. 156(1) asks it for instalments on March 15, June 15, September 15 and
  December 15, unless s. 156.1(2) excepts it: (b) its net tax owing for the year, or for each of the two years before,
  is $3,000 or less; (c) it's a graduated rate estate (it isn't). No tax is withheld from it, so its net tax owing is
  its tax payable, and its instalment base (Reg. 5300) the same. The plan pays by s. 156(1)(b)'s option, as the
  household's default (CRA's reminders) does: March and June a quarter of the base two years before, September and
  December half of what last year's base exceeds half of that one's by. The rest is due on the balance-due day (s.
  156.1(4)), 90 days after the year end.

## 2026

- The holdings earn $50,000 of interest, reinvested ($1,050,000). No instalments: the two years before have no T3.
- T3: taxable income $50,000 at the top rate: federal 33% $16,500.00, Ontario 20.53% $10,265.00 (s. 7.1(1)); minimum tax
  20.5%, $10,250, under the federal tax: $26,765.00, due March 31, 2027.

## 2027

- Instalments: 2026's base $26,765.00, 2025's nil (over $3,000 last year, so s. 156.1(2)(b) doesn't except it, 2027's
  own being over too). March 15 and June 15: a quarter of nil, nothing. September 15 and December 15: half of
  ($26,765.00 - nil/2), $13,382.50 each.
- Paid out of the investments: 2026's $26,765.00 on March 31, $13,382.50 on September 15 and December 15. Growth
  between: January 1 to March 31, 89 days; to September 15, 168; to December 15, 91; to January 1, 17 (365 in all).
  $1,050,000 x 1.05^(89/365) = $1,062,566.22..., less $26,765.00; x 1.05^(168/365), less $13,382.50; x 1.05^(91/365),
  less $13,382.50; x 1.05^(17/365): $1,047,739.06 at the year's end, the year's interest $51,269.06 (51,269.0637...).
- T3: $51,269.06 at the top rate: federal $16,918.79 (16,918.791...), Ontario $10,525.54 (10,525.539...): $27,444.33.
  Instalments (line 51) $26,765.00; the balance, $679.33, is due March 30, 2028, after the plan.
- At Alex's death, December 31, 2027, the last: the heirs' figures count the trust's investments less the tax it still
  owes, $1,047,739.06 - $679.33 = $1,047,059.73.
