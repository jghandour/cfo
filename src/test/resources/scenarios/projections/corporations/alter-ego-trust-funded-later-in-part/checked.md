# An alter ego trust given part of its settlor's account after its creation

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2027) holds a
NON_REGISTERED account, $100,000 at a $60,000 adjusted cost base, growing 5% a year with nothing distributed. Alex
creates an alter ego trust on January 1, 2026 (aged 71; Alex its only income beneficiary, Sam a capital beneficiary) and
on July 1, 2026 transfers it $50,000 of the account. No other income, no expenses, inflation nil. ITA s. 47(1), 70(5),
73(1), (1.01)(c)(ii), (1.02), 104(4)(a), read in src/test/resources/law/.

## The transfer (July 1, 2026)

- The account grown 181 days: $100,000 x 1.05^(181/365) = $102,448.9638..., its cost base $60,000.
- s. 73(1.01)(c)(ii) reaches any transfer by Alex to the trust Alex created (its (1.02) test is the creation's: after
  1999, Alex 65 or older then), so s. 73(1) deems the $50,000 disposed of at its adjusted cost base: its share of the
  identical units' average cost (s. 47(1)), $60,000 x 50,000 / 102,448.9638 = $29,282.87. No gain on Alex's return; the
  trust's cost $29,282.87.
- The account keeps $52,448.96 at a $30,717.13 cost.

## The trust's years

- 2026: before July 1 it holds nothing; grown 184 days, $50,000 x 1.05^(184/365) = $51,245.03. No income.
- 2027: $53,807.28. At the end of December 31, 2027, Alex's death, s. 104(4)(a) deems its property disposed of at fair
  market value: $53,807.28 less $29,282.87, a $24,524.41 gain, $12,262.20 taxable (s. 38(a)).
- 2027 T3: federal 33% x $12,262.20 = $4,046.53; Ontario 20.53% x $12,262.20 = $2,517.43; total $6,563.96 (the exact sum
  written: $6,563.957...), minimum tax lifted for the year of the death (s. 127.55(e)), owed after the plan.

## Alex's death

- The account's remainder, $52,448.96 x 1.05^(184/365) x 1.05 = $56,442.72, is deemed disposed of on the final return
  (s. 70(5)): a $25,725.59 gain over its $30,717.13 cost. The trust's holdings aren't Alex's.
- The heirs' figures count the trust's investments less the T3 tax it still owes: $53,807.28 - $6,563.96 = $47,243.32
  (familyShares).

The final return's tax is the personal tax calculator's, not worked here.

The engine agreed with every figure above.
