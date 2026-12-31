# A funding dividend through a trust whose interest passes the loan's part: the trust has no income to pay out

Worked from the law before the engine ran (2026-11-14). funding-dividends-trust-pays-on-reversionary-gift-beside-loan's
plan (Alex and Sam, spouses, both born 1966, retired, no other income, both dying December 31, 2026; HoldCo's 100 common
held 50 by Alex and 50 by the family trust; HoldCo carries on no business, $500,000 of cash; Ontario; the trust's shares
bought on January 1, 2026 with Alex's $50,000 gift and Sam's $50,000 loan), but $20,000 of living, no CDA, Sam's loan at
20%, and the trust paying SHARES, half to Alex and half to Casey, a dependant born 2015.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 20(1)(c): $50,000 x 20% = $10,000.00 of interest, paid December 31, the trust's deduction; Sam includes it (s.
  12(1)(c)). 20% is over the prescribed rate and paid, so s. 74.5(2) and s. 56(4.2) leave the loan out.
- s. 75(2): the gift's shares' income, half of each of the trust's taxable dividends, is Alex's, with no expense of its
  own; the interest is the loan's shares' expense, kept back out of their half.
- The trust's own income, the s. 3 amount: the loan's shares' dividends grossed up less the $10,000.00 of interest, a
  loss (below). s. 104(6)(b), (13): a beneficiary includes only the part of the trust's income payable to them; with
  none, nothing paid is anyone's under s. 104(13), so nothing Casey is paid is Casey's split income, and s. 74.5(13)
  leaves s. 75(2) on all of it: every dollar paid out of the gift's shares' income is Alex's.

## The draw

The household needs $20,000 on January 1. N of non-eligible dividends: Alex N/2 directly; the trust N/2, of which the
gift's N/4 is paid half each to Alex and Casey, and the loan's N/4 all kept back for the interest (N/4 under $10,000).
Cash to the household: N/2 + N/8 = $20,000, so N = $32,000: Alex $16,000 directly and $4,000 from the trust; Casey's
$4,000 leaves the plan; the trust keeps $8,000 toward the interest, $2,000 short of it (TRUST_CASH_SHORT).

## 2026

- The trust: total income $16,000.00 actual; carrying charges $10,000.00; s. 75(2)'s $8,000.00 allocated to Alex on a
  slip in Alex's name (Alex's $4,000.00 and Casey's $4,000.00); no s. 104(13) slip. Its own: $8,000.00 kept, grossed up
  $9,200.00, less $10,000.00: a non-capital loss of the year of $800.00 (s. 111(8)); net income nil, tax nil.
- Alex's T1, line 12010: $16,000.00 own + $8,000.00 s. 75(2) = $24,000.00 actual, $27,600.00 taxable. Casey's $4,000.00
  is Alex's income, none of it Casey's. Sam: line 12100 $10,000.00.
- Before the fix the household's funding (TrustPayouts.paidOnShares) took Casey's $4,000.00 as split income leaving the
  plan, none of it Alex's: Alex's s. 75(2) would be $4,000.00, taxable dividends $23,000.00.

## After the engine ran

The engine agrees with every figure above: HoldCo's $32,000.00, Alex's $24,000.00 of non-eligible dividends ($27,600.00
taxable, net income), Sam's $10,000.00 of interest, the T3's $8,000.00 slip in Alex's name, its $800.00 non-capital loss
and $2,000.00 short of cash. Alex's and Sam's tax and the estates' figures at the deaths are read from the engine, not
worked here. Its first run, with the fix but the draw's unit payouts not yet told the year has no income, had the T3's
$8,000.00, but Alex's T1 $20,000.00 of non-eligible dividends ($23,000.00 net income): the funding's shares
(`TrustPayouts.paidOnShares`) took Casey's $4,000.00 as split income leaving the plan (before the fix
`interestPastOpenParts` took a year with draws as having income, and the draw's unit payouts are weighed as though the
trust owed no interest).

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $10,000.00, of which s. 127.52(1)(j)(ii) deducts half; income before s. 3(f)'s nil -$800.00
  (above), with the gross-up of $1,200.00 taken off ((f)) and $5,000.00 of the charges added back: adjusted taxable
  income $3,000.00, the minimum amount 20.5% of it, $615.00, the federal tax $615.00 (s. 127.5), its additional tax
  carried over (s. 120.2(3)); Ontario's additional tax $236.34 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess
  x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $232,000.00 to $231,148.66 at the milestones, toHeirs with it). No other figure moves.
