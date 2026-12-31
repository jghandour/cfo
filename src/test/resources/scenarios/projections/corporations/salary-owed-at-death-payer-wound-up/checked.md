Checked by hand (2026-11-30), before the engine ran: salary-owed-at-death-no-spouse with the shareholder dying first.
Jordan, who holds all of OpCo, dies at the end of 2026 and Alex, OpCo's employee, at the end of 2027; they lived
common-law until March 1, 2026, so Jordan has no heir to the shares and Jordan's estate winds OpCo up on January 1,
2027, the day after the year of the death (docs/model/shares-at-death.md). Alex inherits the rest of Jordan's estate.

- 2026 as in salary-owed-at-death-no-spouse up to the pay: OpCo pays what its $30,000 can of the $60,000 due December
  15, $28,511.79 gross (with its $1,488.20 of CPP on it, $0.01 left), so $31,488.21 is still owed (SALARY_NOT_PAID); at
  the year end its net assets are $0.01 less that, −$31,488.20, so Jordan's shares are worth nothing.
- From January 1, 2027 OpCo is gone: what it owed isn't paid in 2027's December 31 attempt or at Alex's death, a
  dissolved payer paying nothing as a closed one doesn't (docs/model/shares-at-death.md); 2027's income is nil and OpCo
  has no 2027 row. The wind-up has nothing to pay them from: OpCo's property went to them on its last day (its $0.01
  left), and its debts come before any distribution (OBCA s. 221(1)(a)).
- Before the fix the 2027 attempt was asked of OpCo with no run to answer it, so it paid the $31,488.21 in full, with
  $2,811.90 withheld, out of nothing.

The engine agreed (the 2026 figures, Alex's tax and Jordan's estate, are the engine's, not worked again here).

2026-12-01: `netWorth.estates` is written as $0 from 2027, where Jordan's estate holds the OpCo shares for Alex, its
heir in the plan, worth nothing (every amount is written, a zero too; empty only where no such estate holds anything
yet). No other figure moved.
