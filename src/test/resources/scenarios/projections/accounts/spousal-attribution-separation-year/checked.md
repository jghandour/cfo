# Spousal RRSP withdrawals in the year of a separation

Checked by hand 2026-10-30, worked before the engine ran. Sam (born 1966-01-01, retired) has a spousal RRSP Alex paid
$8,000 into in 2025 ($10,000). They separate on July 1, 2026; both die at the end of 2027. Attribution is allowed. Sam's
spending takes $4,500 from it on March 2 and on September 1, 2026: each $5,000 withdrawn, $500 withheld (10% up to
$5,000, Reg. 103(4)).

The rule (read at laws-lois.justice.gc.ca 2026-10-30): s. 146(8.3) includes in the contributor's income an amount "in
respect of a registered retirement savings plan that is a spousal ... plan" included "at any time in a taxation year" in
the spouse's income when the contributor "is not living separate and apart from the taxpayer's spouse ... at that time
by reason of the breakdown", up to their premiums in the year and the two before ($8,000). The engine judged the couple
by the year's end, so neither was attributed.

2026:
- March 2: together, so Alex's: $5,000, under the $8,000. September 1: apart, Sam's. The SPOUSAL_ATTRIBUTION warning
  says $5,000.
- Alex $5,000 of income, Sam $5,000 ($10,000 − $5,000): each under the basic personal amounts, no tax. The spouse amount
  in the separation year (s. 118(1)(a) C.1, each one's income to July 1: Alex $5,000, Sam nil) saves neither anything,
  so neither claims it.

2027: nothing left in the plan; chequing $50,000 + the $1,000 withheld refunded + $1,201 of sales tax credits (not
worked here) = $52,201.
