# Alex's gift beside Sam's loan, the interest past the loan's shares' dividends but within their gross-up: the trust has income

Worked from the law before the engine ran (2026-11-14). As family-trust-reversionary-gift-beside-loan-at-a-loss (Alex's
$50,000 gift and Sam's $50,000 loan at 10% buy OpCo's shares on January 1, 2026; the trust pays half each to Alex and to
Casey, a dependant born August 1; Ontario), but OpCo's non-eligible dividends $4,500 on June 30 and $4,500 on December
31: the loan's shares' $4,500.00 of them is under the $5,000.00 of interest, their $5,175.00 grossed up over it.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 20(1)(c): $50,000 x 10% = $5,000.00 of interest, the trust's deduction; 10% is over the prescribed rate and paid,
  so s. 74.5(2) and s. 56(4.2) leave the loan out.
- s. 75(2): the gift's shares' income, half of each dividend, $4,500.00 in all, is Alex's, with no expense of its own.
- The trust's own income, the s. 3 amount: the loan's shares' $4,500.00 of dividends, all kept back for the interest (so
  none designated under s. 104(19)), included grossed up, $5,175.00 (s. 82(1)(b)), less the $5,000.00: $175.00, income,
  not a loss. The T3 nets it so: what it keeps is grossed up, the interest its carrying charges.
- s. 104(13), (6)(b): the trust has income, so a beneficiary's payout of it is included in their income; Casey's, a
  minor's dividend through a trust, is split income (s. 120.4(1) "split income" (a)(i), through s. 104(19)), and s.
  74.5(13) leaves it Casey's: s. 75(2) doesn't apply "to any amount that is included in computing a specified
  individual's split income". With Casey's payout included, the trust's income is its own $175.00 plus Casey's part,
  enough for all of it.

## The kept-back convention (docs/model/trusts.md, Conventions)

The interest comes out of the loan's shares' part of each dividend in date order: June's $2,250.00 and December's
$2,250.00, $500.00 of it left for the trust's cash.

## 2026

- June 30: the gift's $2,250.00 paid out or kept: Alex $1,125.00, $1,125.00 kept (Casey unborn). Both Alex's (s. 75(2)),
  Alex's payout not split income, as in the -at-a-loss and -by-dividend scenarios.
- December 31: the gift's $2,250.00: Alex $1,125.00, Alex's (s. 75(2)); Casey $1,125.00, split income, Casey's (s.
  104(13), s. 74.5(13)).
- s. 75(2) in all: $3,375.00, a slip in Alex's name; a s. 104(13) slip to Casey, $1,125.00.
- T3: total income $9,000.00 actual; carrying charges $5,000.00; s. 75(2)'s $3,375.00 and Casey's $1,125.00 deducted (s.
  104(6)(b): within the trust's $1,300.00 of income left once s. 75(2)'s is out); the gross-up on the $4,500.00 kept,
  $675.00: net income $175.00, taxable income $175.00. Federal tax 33% x $175.00 = $57.75, less the non-eligible
  dividend credit 9/13 x $675.00 = $467.31: nil. Ontario's under its credit too: nil.
- The trust's cash at the year end: $9,000.00 received less $3,375.00 paid out less $5,000.00 interest = $625.00.
- Alex's T1: line 12010 $3,375.00 actual, $3,881.25 taxable; under the basic personal amount, tax nil. Sam's: line 12100
  $5,000.00, tax nil. Casey's $1,125.00 leaves the plan, Casey's (TRUST_DEPENDANT_ALLOCATION).

Before the fix the engine compared the interest with the loan's shares' dividends at their actual amount ($5,000.00 over
$4,500.00), found no income, and made Casey's $1,125.00 Alex's too: s. 75(2) $4,500.00, though the T3 shows $175.00 of
income.

## 2027

No dividend; $5,000.00 interest: the trust's $625.00 gone and $4,375.00 short (TRUST_CASH_SHORT), its T3 a $5,000.00
non-capital loss of the year, tax nil; Sam line 12100 $5,000.00.

## After the engine ran (2026-11-14)

The engine agrees on every figure above: the slips (Alex $3,375.00 under s. 75(2), Casey $1,125.00), net income $175.00,
federal tax on it $57.75 under the $467.31 credit, Ontario's $35.93 under its $154.54, the cash $625.00 and 2027's
$4,375.00 short with its $5,000.00 non-capital loss.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $5,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $175.00 with the gross-up of
  $675.00 taken off ((f)) and $2,500.00 of the charges added back: adjusted taxable income $2,000.00, the minimum amount
  20.5% of it, $410.00, the federal tax $410.00 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $157.56 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  -$3,375.00 to -$3,942.56 at the milestones, toHeirs with it). No other figure moves.
