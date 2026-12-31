# Alex's gift bought half the shares, Sam's loan the other half: the gift's income carries none of the interest

Worked from the law before the engine ran (2026-11-14, an independent review's finding). Alex and Sam, spouses, both
born 1970, retired, no other income (the plan runs 2026 and 2027). On January 1, 2026 the family trust subscribes for
all of OpCo's common shares with $100,000: $50,000 Alex's gift, $50,000 Sam's loan at 4%, interest paid each year. Alex,
its one beneficiary, has a capital interest (left out, true), so the gift's shares may revert to Alex. OpCo pays a
$4,000 non-eligible dividend on December 31, 2026; the trust keeps everything (KEEP). Ontario.

## The loan's interest

$50,000 x 4% x 365/365 = $2,000.00 a year, paid December 31: the trust deducts it (s. 20(1)(c), T3 line 15), Sam
includes it (s. 12(1)(c), T1 line 12100). 4% is over the 3% prescribed rate when it was made (Reg. 4301(c)) and paid, so
s. 74.5(2) and s. 56(4.2) leave Sam's loan out of s. 74.1, s. 74.3 and s. 56(4.1).

## 2026

- The trust's income by the property it's from: the shares the gift bought, half of the $4,000, $2,000.00, with no
  expense; the shares the loan bought, $2,000.00 less the interest on the money borrowed to buy them (s. 20(1)(c)), nil.
- s. 75(2): the gift's shares are property substituted for Alex's $50,000 (s. 248(5)), held on condition that they may
  revert to Alex ((a)(i)), Alex alive and resident in Canada all year: "any income ... from the property", $2,000.00, is
  deemed Alex's, a taxable dividend (non-eligible). Not s. 74.5(13)'s: no one's split income (it's kept).
- Nothing is paid out, so no s. 104(13) amount; s. 74.3 has no designated person's income to work on.
- T3: total income $4,000.00 (line 3, actual); carrying charges $2,000.00; the s. 75(2) income in Alex's name, $2,000.00
  (its slip); the trust's own dividend left, $2,000.00 actual, grossed up $300.00; net and taxable income $300.00.
  Federal 33% x $300 = $99.00 less 9/13 x $300 = $207.69: nil. Ontario 20.53% x $300 = $61.59 less 2.9863% x $2,300 =
  $68.68: nil. Tax nil. (After the engine ran: it gives Ontario's credit as 22.895% of the $300 gross-up, $68.685,
  $68.69, the rate the 2.9863% above was rounded from; tax nil either way.)
- The trust's cash at the year end: $4,000 - $2,000 interest = $2,000.00 (the s. 75(2) income brings no money to Alex).
- Alex's T1: line 12010 $2,000.00 actual, $2,300.00 taxable; under the basic personal amount, tax nil. Sam's: line 12100
  $2,000.00; tax nil.

Before this fix the engine gave the gift its share of what bought the shares, one half, of the $2,000 net of the
interest: $1,000 Alex's, the trust's own dividend $3,000 (gross-up $450, net income $450, tax nil still).

## 2027

No dividend; the $2,000.00 interest leaves the trust's cash at nil, its T3 a $2,000.00 non-capital loss, tax nil; Sam
line 12100 $2,000.00, tax nil.

## After the engine ran (2026-11-14)

The engine agrees on every figure above (the Ontario credit's cent as noted).

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $2,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $300.00 with the gross-up of
  $300.00 taken off ((f)) and $1,000.00 of the charges added back: adjusted taxable income $1,000.00, the minimum amount
  20.5% of it, $205.00, the federal tax $205.00 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $78.78 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $6,000.00 to $5,716.22 at the milestones, toHeirs with it). Paid from cash the interest also needs, it leaves the
  trust short in 2027: TRUST_CASH_SHORT, $283.78. No other figure moves.
