# Alex's gift beside Sam's loan, the interest past the loan's shares' dividends: the trust has no income to pay out

Worked from the law before the engine ran (2026-11-14). As family-trust-reversionary-gift-beside-loan-by-dividend
(Alex's $50,000 gift and Sam's $50,000 loan buy OpCo's shares on January 1, 2026; the trust pays half each to Alex and
to Casey, a dependant born August 1; Ontario), but the loan at 10% and OpCo's dividends $2,000 on June 30 and $2,000 on
December 31.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 20(1)(c): $50,000 x 10% = $5,000.00 of interest, the trust's deduction. 10% is over the 3% prescribed rate and
  paid, so s. 74.5(2) and s. 56(4.2) leave the loan out.
- s. 75(2): the gift's shares' income, half of each dividend, $2,000.00 in all, is Alex's, with no expense of its own.
- The trust's own income, the s. 3 amount: the loan's shares' $2,000.00 of dividends, grossed up $2,300.00 (s.
  82(1)(b)), less the $5,000.00, a loss: $2,700.00, its non-capital loss (s. 111(8)); what s. 75(2) makes Alex's is none
  of its income to absorb it.
- s. 104(6)(b), (13): a beneficiary includes only the part of the trust's income payable to them; with none, nothing
  paid is anyone's income under s. 104(13). So nothing Casey is paid is included in Casey's split income, and s.
  74.5(13), which takes out only "any amount that is included in computing a specified individual's split income",
  leaves s. 75(2) on all of it: every dollar paid out of the gift's shares' income is Alex's.

## The kept-back convention (docs/model/trusts.md, Conventions)

The interest comes out of the loan's shares' part of each dividend, in date order: June's $1,000.00 and December's
$1,000.00, $3,000.00 of it left unpaid by the dividends (the trust's cash goes below nil, TRUST_CASH_SHORT).

## 2026

- June 30: the gift's $1,000.00 paid out or kept: Alex $500.00, $500.00 kept (Casey unborn). Both Alex's (s. 75(2)).
- December 31: the gift's $1,000.00: Alex $500.00, Casey $500.00, both Alex's (s. 75(2)), Casey's not split income.
- s. 75(2) in all: $2,000.00, a slip in Alex's name; no s. 104(13) slip to anyone.
- T3: total income $4,000.00 actual; carrying charges $5,000.00; the s. 75(2) $2,000.00; net income nil; the year's
  non-capital loss $2,700.00; tax nil.
- The trust's cash: $4,000.00 less $1,500.00 paid out less $5,000.00 interest, $2,500.00 short.
- Alex's T1: line 12010 $2,000.00 actual, $2,300.00 taxable, tax nil. Sam's: line 12100 $5,000.00, tax nil. Casey's
  $500.00 leaves the plan, none of it Casey's income.

## 2027

No dividend; $5,000.00 more interest: the trust $7,500.00 short, its T3 a $5,000.00 non-capital loss of the year, tax
nil; Sam line 12100 $5,000.00.

## After the engine ran (2026-11-14)

The engine agrees on every figure above (2027's losses $7,700.00 with 2026's carried). Without the T3 fix in the same
commit its 2026 non-capital loss would be $700.00 (T3Return as it read): s. 75(2)'s $2,000.00 was left in the income the
interest came off. Nor would the household have booked Casey's $500.00 as Alex's (`TrustPayouts.householdFlows` dropped
every payout to a dependant): with it, Alex's net income is the $2,300.00 above, as the T3's slip in Alex's name has it.
The warning that Casey's $500.00 leaves the plan stays: the money does, though the income is Alex's.
