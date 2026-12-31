Checked by hand when added (2026-10-25).

Alex dies on December 31, 2027 holding a fund worth $20,000 that cost $120,000; their income is the interest on $600,000
of bonds (5%, reinvested).

- 2026: $30,000 of interest. Federal 14% × $30,000 − 14% × $16,452 = $1,896.72 (tax/personal/2026/federal.json); Ontario
  5.05% × $30,000 − 5.05% × $12,989 = $859.06 and the health premium, $300 (6% over $20,000, at most $300;
  tax/personal/2026/on.json): $3,055.78.
- 2027, the final return: the deemed sale at death loses $100,000 on the fund and $662.24 on the bonds (their reinvested
  interest raised the cost above their value): a net capital loss of $50,331.12 (half). It comes off the year's other
  income, the $32,162.24 of interest, down to none (s. 111(2)), leaving $18,168.88.
- That's carried back (T1A) to 2026, the year before the death, where it comes off any income, not only gains (s.
  111(2)): 2026's taxable income $30,000 − $18,168.88 = $11,831.12, under the basic personal amount and the health
  premium's $20,000: no tax. The refund is all of 2026's $3,055.78, booked on December 31, 2027 (the plan's last year).

2026-10-25: the year's sources show the personal tax refunded (taxRefunds: what each person got back on a day, net of
what they paid on it), counted under no source before. 2027: 6,111.56 on December 31, the year's 3,055.78 of instalments
back (the final return owes nothing) and the 3,055.78 carried back. No other number moved.

2026-10-25: a holding's yields are their share of what it grows over each period (the rate × ((1+r)^t − 1) / r, not × t:
simple interest over a year of periods paid more than the holding earned, s. 12(3)), so no excess goes into the cost
base to come back as a capital loss. 2027's interest is $31,500 (5% of $630,000, was $32,162.24) and the bonds lose
nothing at the death (was $662.24); the net capital loss of $50,000 comes off $31,500 of other income, leaving $18,500
to carry back (2026's taxable income $11,500, still no tax).

2026-10-25: the final return's own net capital loss comes off taxable income (line 25300, s. 111(2)), not net income
(line 12700 can't be negative, s. 3(b)): 2027's net and total income are the $31,500 of interest, and $31,500 of the
loss is the line 25300 deduction; taxable income, the tax and the $18,500 carried back are as they were.

Re-checked 2026-12-05, the refund's booking only: a loss carried back from the plan's last year is decided after the
run, on the final return as filed with the gains the death deems (docs/model/projection.md, Carry-backs decided after
the run; none here, so the figures are the same). The $3,055.78 is the estate's after the plan: 2027's `taxOwing` and
`reassessedTax` are -$3,055.78, its `taxRefunds` and `taxSettled` the final return's own $3,055.78 alone, the closing
chequing $3,055.78 less.
