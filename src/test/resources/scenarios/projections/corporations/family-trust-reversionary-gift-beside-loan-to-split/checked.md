# Alex's gift and Alex's interest-free loan each bought half the shares: what s. 75(2) leaves Sam is all the loan's (s. 56(4.1))

Worked from the law before the engine ran (2026-11-14, an independent review's finding).
family-trust-loan-before-union's plan (Alex and Sam marry on January 1, 2027, so in 2026 Sam is no designated person in
respect of Alex, s. 74.5(5), and s. 74.3 doesn't reach Sam; not at arm's length all the same, the plan's people one
household), with OpCo's $10,000 non-eligible dividend on December 31, 2026. On January 1, 2026 the family trust
subscribes for all of OpCo's common shares with $100,000: $50,000 Alex's gift, $50,000 Alex's loan at 0% (`mainReasons`
left true). Alex is a capital beneficiary only (no income interest), so the gift's shares may revert to Alex; the trust
pays Sam all its income (SHARES, Sam 1). Both born 1970, retired, no other income; the plan runs 2026 and 2027. Ontario.

## The loan

No interest: nothing for the trust to deduct (s. 20(1)(c)) or Alex to include (s. 12(1)(c)). 0% is under the prescribed
rate (3% on January 1, 2026), so neither s. 56(4.2) nor s. 74.5(2) takes the loan out.

## 2026

- The trust's income by the property it's from: the gift's shares, half of the $10,000, $5,000.00; the loan's shares,
  $5,000.00 less no interest, $5,000.00.
- Paid out: all $10,000.00 to Sam on the day, non-eligible (s. 104(19)), not split income (no related business), so s.
  74.5(13) leaves s. 75(2) and s. 56(4.1) on it (s. 56(5)).
- s. 75(2): the gift's shares are property substituted for Alex's $50,000 (s. 248(5)), held on condition that they may
  revert to Alex ((a)(i)), Alex alive and resident all year: "any income ... from the property", $5,000.00, is deemed
  Alex's, on a slip in Alex's name. It is no income of the trust's to deduct or Sam's to include.
- s. 56(4.1): the trust received a loan from Alex ((a)(i), not at arm's length with Sam, not a trust), Sam is
  beneficially interested in it, and one of its main reasons was to have its income taxed in Sam's hands ((b)). What s.
  104(13) includes in Sam's income is the trust's income paid Sam: after s. 75(2), the trust's only income is the loan's
  shares' $5,000.00, so all of Sam's $5,000.00 is income "from the property" the loan enabled the trust to acquire
  ((b)(ii)), deemed Alex's and not Sam's ((c)(i)), Alex resident all year. Neither exception: s. 74.1 doesn't apply to
  it, nor would it but for s. 74.5(3) (Sam no spouse in 2026); s. 75(2) doesn't apply to it (a genuine loan is no
  property held on its conditions, docs/model/trusts.md; s. 75(2)'s income is the gift's shares' alone).
- T3: total income $10,000.00; the s. 75(2) income in Alex's name, $5,000.00; allocations $5,000.00 (the slip in Alex's
  name, s. 56(4.1)'s "as that of the transferor"); net and taxable income nil, tax nil.
- The trust's cash at the year end: $10,000 in, $10,000 paid, nil.
- T1s: Alex line 12010 $10,000.00 actual ($5,000 s. 75(2)'s, $5,000 s. 56(4.1)'s), $11,500.00 taxable, with no spouse
  amount (single in 2026); the tax is the personal tax calculator's on those lines. Sam: nothing.

Before this fix the engine measured the loan's shares' share against the trust's whole income from OpCo, s. 75(2)'s part
among it (one half), and applied it to what s. 75(2) left Sam: $2,500.00 Alex's under s. 56(4.1), $2,500.00 Sam's.

## 2027

Spouses now, but no dividend and no interest: the trust has no income, its cash nil; nothing on either T1 from it.

## After the engine ran (2026-11-14)

The engine agrees on every figure above: two slips in Alex's name of $5,000.00 each (one s. 75(2)'s), Alex's $10,000.00
actual and $11,500.00 taxable, Sam nothing, the trust's net income and cash nil. The figures before the fix are read
from the code, not run.
