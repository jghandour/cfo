Checked by hand when added (2026-12-12), the contribution room statement only, before the fix ran: Alex opens 2026 with
unused RRSP deduction room of −$10,000 (`rrspRoom`, a net past service pension adjustment's, say), earns a $16,666.67
salary in 2026 and none after, contributes nothing and dies at the end of 2027.

- 2026, the start year (its new room is in the room given): A −$10,000, B nil; the deduction limit, A + B + R − C, is
  below nil, so nil (s. 257); the unused room "can be positive or negative" (s. 146(1)), so the statement opens at
  −$10,000 (T4040 Chart 3 line 44 less line 45) and leaves −$10,000 (`roomRemaining`; was $0 and $0).
- 2027: A −$10,000 (2026's A + B − D, nothing deducted); B the lesser of the dollar limit and 18% of 2026's earned
  income, $16,666.67 × 18% = $3,000.00, no pension adjustment; the limit −$7,000, so nil; the statement opens at
  −$10,000, takes $3,000 of new room and leaves −$7,000, the unused room at the end of 2027 (was −$3,000 and $0).
- Nothing else in the response depends on the statement: the year's tax, balances and estate were recorded from the
  engine, not worked by hand.
