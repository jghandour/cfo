# A spousal RRSP moved into the annuitant's own RRSP, held while attributed

Checked by hand 2026-10-30: spousal-transfer-into-own-rrsp's plan with attribution avoided (Strategy's hold, the
default). Its figures were worked before the engine ran; the payment's source and the hold's date were worked by hand
and the engine agreed when run.

The spousal RRSP is held until January 1 after Alex's last contribution is out of the window (2025 + 3 = 2028), at the
latest January 1 of the year Alex dies (2027: s. 146(8.7)(a)): 2027-01-01. A direct transfer out of it isn't a
withdrawal, so it still moves on February 2. Sam's RRSP becomes Alex's spousal plan then, so it's held the same way from
then: `lockedPeriods` 2026-01-01 to 2027-01-01 on both.

2026:
- January 15: $2,000 withdrawn, $200 withheld, before the transfer: Sam's income.
- February 2: $10,000 moves directly: Sam's RRSP $11,000.
- March 2: the $4,000 can't come from Sam's RRSP (held), so chequing pays it.
- Sam's death: the $11,000 left is paid to Alex (no RRSP to roll it into) and taxed to him; chequing $100,000 − $4,000 +
  $11,000 = $107,000. No attribution: nothing came out of a spousal plan but at the death.
- Alex: $11,000, Sam: $2,000, no tax.

2027: chequing $107,000 + $200 refunded + $600.50 of sales tax credits = $107,800.50 (the credits not worked here;
transfer-between-annuitants-plans has the same).
