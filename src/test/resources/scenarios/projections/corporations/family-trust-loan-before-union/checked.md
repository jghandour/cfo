# Alex lends the trust $100,000 at 1% before Sam is Alex's spouse: Sam's income from it is Alex's (s. 56(4.1))

Worked from the law before the engine ran (2026-11-11). family-trust-loan-spouse-low-rate's plan (the loan at 1%,
interest paid, `mainReasons` left true: one of the loan's main reasons was to have its income taxed in Sam's hands), but
Alex and Sam marry on January 1, 2027: in 2026 Sam is no spouse of Alex's, so no designated person (s. 74.5(5)), and s.
74.3 doesn't reach Sam. Not at arm's length all the same: the plan's people are one household (the plan's reading,
docs/model/trusts.md).

## The loan's interest

$100,000 x 1% x 365/365 = $1,000.00 a year, paid December 31: the trust deducts it (s. 20(1)(c), T3 line 15) and Alex
includes it (s. 12(1)(c), T1 line 12100).

## Not for value

1% is under the prescribed rate in effect when the loan was made (3% on January 1, 2026), so neither s. 56(4.2) nor s.
74.5(2) applies.

## 2026

- The trust's income to pay out: $120,000 - $1,000 = $119,000.00, all Sam's, non-eligible dividends designated under s.
  104(19), not split income (no related business).
- s. 56(4.1): the trust received a loan from Alex ((a)(i): an individual not dealing at arm's length with Sam, not a
  trust), Sam is beneficially interested in it, and one of its main reasons was to have its income taxed in Sam's hands
  ((b)). Sam's income from the property the loan enabled the trust to acquire ((b)(ii): OpCo's shares, all bought with
  it) is the whole payout, $119,000.00, Alex's and not Sam's ((c)(i)), Alex resident all year; s. 74.1 doesn't apply to
  it (nor would it but for s. 74.5(3)), nor s. 75(2), and it isn't split income (s. 56(5)).
- T3: as family-trust-loan-spouse-low-rate's (total income $120,000.00, carrying charges $1,000.00, allocations
  $119,000.00 on Sam's slip, net and taxable income $150.00, tax nil).
- T1s: Alex line 12010 $119,000.00 actual, $136,850.00 taxable, and line 12100 $1,000.00, with no spouse amount (single
  in 2026); the tax is the personal tax calculator's on those lines. Sam: nothing.

## 2027

Spouses now, but no dividend: the $1,000.00 interest leaves the trust's cash at -$1,000.00, its T3 a $1,000.00
non-capital loss, tax nil; Alex line 12100 $1,000.00.

## 2026-11-11: the slips (a review of slice 6)

The trust's T3 now reports the income the attribution rules make another's and issues the slip in that person's name
(T4013, Exceptions and limits to income allocations and Transfers and loans of property: s. 75(2)'s "as that of the
contributor", s. 74.3's and s. 56(4.1)'s "as that of the transferor"). Re-recorded: the slip's name (the lender's). No
tax, income or cash moves: only the T3's income and allocations (each allocation deducted, s. 104(6), so the trust's
taxable income is as before) and the slip's name.

## 2026-11-11: TRUST_CASH_SHORT (a review of slice 6)

The trust pays its loan's interest from cash it doesn't have, its year-end cash below nil: now warned (TRUST_CASH_SHORT,
the shortfall). No figure moves.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $30,000.00 (the trust's part of the wind-up payout), toHeirs $130,313.07 up by it; no other figure
moves.

## 2026-11-11: the trust's cash and investments in the heirs' figures

At the end of the plan the heirs' figures count what the trust holds for the family, untaxed at the death as its shares
are: its cash -$1,000.00 and investments $0.00 at the last year's end, less the T3 tax it still owes, $0.00
(docs/model/trusts.md). familyShares $30,000.00 to $29,000.00, toHeirs $130,313.07 to $129,313.07 (real the same, the
plan's inflation nil). No other figure moved.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $1,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $150.00 with the gross-up of
  $150.00 taken off ((f)) and $500.00 of the charges added back: adjusted taxable income $500.00, the minimum amount
  20.5% of it, $102.50, the federal tax $102.50 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $39.39 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $29,000.00 to $28,858.11 at the milestones, toHeirs with it). No other figure moves.
