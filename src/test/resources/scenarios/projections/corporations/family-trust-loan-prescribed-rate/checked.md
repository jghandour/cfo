# Alex lends the trust $100,000 at the prescribed rate: its income stays Sam's (s. 74.5(2))

Worked from the law before the engine ran (2026-11-11). family-trust-spouse-gift's OpCo (the trust holds all 100 common
shares; a $120,000 non-eligible dividend to it on December 31, 2026; OpCo carries on no business, so no related business
and no TOSI), but the trust's property is a loan: Alex lends it $100,000 on January 1, 2026 at 3%, interest paid, with
which it subscribed for the shares. Its one beneficiary is Sam, Alex's spouse all year (a designated person, s.
74.5(5)(a)), EQUAL.

## The loan's interest

Simple interest from January 1 to December 31: $100,000 x 3% x 365/365 = $3,000.00 a year, paid December 31 (the plan's
convention, within s. 74.5(2)(b)'s 30 days). The trust deducts it (s. 20(1)(c), T3 line 15); Alex includes it (s.
12(1)(c), T1 line 12100).

## No attribution

The rate charged, 3%, is the prescribed rate in effect when the loan was made (January 1, 2026: 3%, Income Tax
Regulations s. 4301(c); reference/tax/prescribed-rates.json), and each year's interest is paid within 30 days of the
year's end: s. 74.5(2) takes s. 74.1(1) away from Sam's income from the property, so s. 74.3(1)(a) moves nothing.

## 2026

- The trust's income to pay out (the convention: its dividends less the year's interest, kept back for the lender, s.
  104(6)(b)): $120,000 - $3,000 = $117,000.00, all Sam's, non-eligible dividends designated under s. 104(19), not split
  income.
- T3: total income (line 13) $120,000.00; carrying charges (line 15) $3,000.00; allocations (line 29) $117,000.00; the
  gross-up of the $3,000 of dividends kept, 15% (line 31): $450.00; net and taxable income $450.00. Federal 33% x $450 =
  $148.50, less the dividend tax credit on the kept dividends' gross-up, 9/13 x $450 = $311.54: nil. Minimum tax:
  adjusted taxable income $450 less the gross-up $450 = nil, so none. Ontario 20.53% x $450 = $92.39, less its
  non-eligible credit 2.9863% x $3,450 = $103.03: nil. Tax nil. Sam's slip: box 23 $117,000.00, taxable $134,550.00,
  federal credit 9/13 x $17,550 = $12,150.00. No non-capital loss ($117,000 of income before the allocations).
- The trust's cash at the year end: $120,000 received - $117,000 paid out - $3,000 interest = nil.
- T1s: Alex line 12100 $3,000.00, under the basic personal amount: no tax. Sam line 12010 $117,000.00 actual,
  $134,550.00 taxable, the spouse amount less Alex's $3,000 net income; Sam's tax is the personal tax calculator's on
  those lines.

## 2027

No dividend. The interest, $3,000.00, is paid from the trust's cash (nil): it ends at -$3,000.00 (the plan doesn't
borrow for it). T3: total income nil, carrying charges $3,000.00, so net income nil and a non-capital loss of $3,000.00
(s. 111(8)), carried in `nonCapitalLosses`; tax nil. Alex line 12100 $3,000.00, no tax.

## 2026-11-11: TRUST_CASH_SHORT (a review of slice 6)

The trust pays its loan's interest from cash it doesn't have, its year-end cash below nil: now warned (TRUST_CASH_SHORT,
the shortfall). No figure moves.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $30,000.00 (the trust's part of the wind-up payout), toHeirs $136,236.91 up by it; no other figure
moves.

## 2026-11-11: the trust's cash and investments in the heirs' figures

At the end of the plan the heirs' figures count what the trust holds for the family, untaxed at the death as its shares
are: its cash -$3,000.00 and investments $0.00 at the last year's end, less the T3 tax it still owes, $0.00
(docs/model/trusts.md). familyShares $30,000.00 to $27,000.00, toHeirs $136,236.91 to $133,236.91 (real the same, the
plan's inflation nil). No other figure moved.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $3,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $450.00 with the gross-up of
  $450.00 taken off ((f)) and $1,500.00 of the charges added back: adjusted taxable income $1,500.00, the minimum amount
  20.5% of it, $307.50, the federal tax $307.50 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $118.17 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $27,000.00 to $26,574.33 at the milestones, toHeirs with it). No other figure moves.
