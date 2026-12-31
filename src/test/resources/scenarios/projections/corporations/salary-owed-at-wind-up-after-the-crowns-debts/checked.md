Checked by hand (2026-12-01), after the engine ran (a probe of this request was run first):
salary-owed-at-death-payer-wound-up with $20,000 more in OpCo, in investments at their cost, so OpCo has property left
at its wind-up but not enough for both the Crown and Alex's wages. Jordan's estate winds OpCo up on January 1, 2027
(docs/model/shares-at-death.md).

- The $60,000 due December 15, 2026: OpCo pays $47,388.62 gross (Alex's employment income), with $5,810.70 of tax and
  $2,611.37 of CPP withheld (EI-exempt), so $38,966.55 net, its $30,000 of cash and $8,966.55 of investments sold. Its
  own $2,611.37 of CPP makes the payroll $49,999.99, and the remittances it owes $5,810.70 + $2,611.37 + $2,611.37 =
  $11,033.44, due in January.
- $60,000 − $47,388.62 = $12,611.38 of wages is still owed (SALARY_NOT_PAID), less than three months' wages ($15,000),
  so within OBCA s. 221(1)(b)'s preference.
- The ranking: the $8,422.07 withheld is held in trust and no part of OpCo's property (ITA s. 227(4), (4.1); CPP s.
  23(3), (4)); the employer's $2,611.37 is a debt due to the Crown (CPP s. 23(1)), which s. 221(1)(b) doesn't put the
  wages ahead of (Legislation Act, 2006 s. 71). So the $11,033.45 of investments left go to the Crown's $11,033.44 and
  the wages get nothing: OpCo keeps the $11,033.45 (portfolio), still owes the $12,611.38 (salariesOwing), net assets
  $11,033.45 − $11,033.44 − $12,611.38 = −$12,611.37, Jordan's shares worth nothing. Were the employer's share behind
  the wages, Alex would have been paid $2,611.37 more.

The engine agreed (Alex's tax and Jordan's estate are the engine's, not worked again here).

2026-12-01: `netWorth.estates` is written as $0 from 2027, where Jordan's estate holds the OpCo shares for Alex, its
heir in the plan, worth nothing (every amount is written, a zero too; empty only where no such estate holds anything
yet). No other figure moved.
