# The first year's optimal split kept nearest the opening's line 21000

Checked on 2026-11-29. The rule (of the splits within five cents of the least tax, the nearest to last year's,
PensionSplitting.LeastTax.NEAR_THE_LEAST) is the calculator's, hand-checked in `PersonalTaxWorkedExamplesTest` on the
same incomes; this scenario checks what the projection adds: the opening's line 21000 read as the first year's last-year
split, and the committed split read the year after. The figures are the engine's, compared with the same plan without
the opening's line 21000.

Alex and Sam, both 70 at the start (born January 1, 1956), married before the plan, each a RRIF of $1,040,000: the 2026
minimum 1/(90 − 70) × $1,040,000 = $52,000 each (Reg. 7308(4)), the calculator scenario's incomes. The opening gives
Alex's line 21000 last year, $1,000.00 (`splitPensionDeduction`); the split's policy is the least tax.

- 2026: without the opening's line 21000 the split is the least, Alex giving $4,000.00 (Alex's tax $4,693.60, Sam's
  $6,682.67, $11,376.27), as the calculator scenario's least. With it, the split nearest $1,000.00 within five cents:
  $3,999.71 ($11,376.32 together), on Alex's line 21000 and Sam's line 11600.
- 2027: last year's committed split, $3,999.71, is the one kept.

2026-12-07, the pension split search on the pieces where the couple's tax is convex (docs/model/personal-tax.md, Pension
split stability): of the cents it files it takes the smallest within a cent of the least it filed, its promise the
couple's tax within $1.20 of the least. The splits move by that rule alone (the same moves at the pension split branch's
tip, before shares at death's line 100), nothing else read:
- 2026 and 2027: Alex's split $3,999.71 to $3,999.64, the split nearest $1,000.00 within five cents of the new least
  ($3,999.91, $11,376.29 together): Alex's tax $4,693.72 to $4,693.76 and Sam's $6,682.60 to $6,682.58 ($11,376.34
  together) in 2026; $481,643.92 to $481,643.96 and $485,925.96 to $485,925.93 in 2027, kept as last year's.

2026-12-08, the pension split search's cuts and its tie rule's edge guessed where they were halved, its pieces searched
under the least filed so far (docs/model/personal-tax.md, Pension split stability): the rule and its promise as before,
the edge another of the cents where the couple's tax, written to the cent, crosses the window. The splits move by that
alone, nothing else read:
- 2026 and 2027: Alex's split $3,999.64 to $3,999.65, the couple's tax flat there at the cent.
