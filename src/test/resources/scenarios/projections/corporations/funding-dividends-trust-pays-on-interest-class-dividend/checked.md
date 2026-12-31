# A trust owing interest, a funding dividend before its class dividend: the interest comes out of the earlier

Worked from the law before the engine ran (2026-11-11). funding-dividends-trust-pays-on-interest's plan (Alex 50 of
HoldCo's 100 common, the family trust 50, EQUAL to Alex and Sam; a $10,000 CDA; $40,000 of living on January 1; the
trust owing $3,000 of interest for 2026 to a lender outside the plan; both die December 31, 2026; no business, so no
TOSI) with one change: HoldCo declares a $10,000 non-eligible dividend on the common shares on July 1, 2026.

## The interest

The trust keeps its interest back out of its taxable dividends in date order until used up (docs/model/trusts.md,
Conventions; s. 104(6)(b) deducts only what's payable): the funding's January 1 dividend comes first, so all $3,000
comes out of it, and the July 1 dividend is paid on whole.

## The dividends

- January 1, as in funding-dividends-trust-pays-on-interest: D = $48,000 ($10,000 capital), Alex $24,000, the trust
  $24,000 ($5,000 capital kept, $19,000 non-eligible, $3,000 kept back, $16,000 paid on, $8,000 each).
- July 1: $5,000 to Alex, $5,000 to the trust, all paid on: $2,500 each. The household keeps the $10,000.
- Alex's line 12010: $19,000 + $5,000 own, $8,000 + $2,500 through the trust: $34,500 actual, $39,675 taxable. Sam's:
  $10,500 actual, $12,075 taxable.
- The tax settled in the year at the deaths, as in funding-dividends-trust-pays-on-interest (the year's income without
  the deemed disposition at death, whose tax is the estate's): Alex's federal tax nil (14% x $39,675 = $5,554.50, less
  the basic personal amount $2,303.28, the spouse amount 14% x ($16,452 - $12,075) = $612.78 and the dividend tax credit
  9/13 x $5,175 = $3,582.69); Ontario nil after the basic personal amount, the dividend tax credit (2.9863% x $39,675 =
  $1,184.81) and the tax reduction; the health premium (Taxation Act, 2007 s. 24) $300 + 6% x $3,675, capped at $450:
  $450.00. Sam nil. Paid from the $10,000 the household kept in July, so no December dividend: the household ends the
  year with $9,550.
- Declared in the year: $48,000 + $10,000 = $58,000; HoldCo's cash $442,000.

## The trust's 2026 T3

Non-eligible dividends $24,000.00; carrying charges $3,000.00; allocations $21,000.00 ($10,500 each); the $3,000 kept,
grossed up: net and taxable income $450.00, no tax (as in funding-dividends-trust-pays-on-interest).

Without the fix, the July 1 dividend's payouts, decided as the year started, kept $3,000 back again: $2,000 paid on, the
household $3,000 short of what the T3 pays out.

Corrected after the engine ran (2026-11-11): first worked with a December 31 dividend for the $450 (X = $450, $58,450
declared), forgetting the $10,000 the household kept in July pays it; the engine drew none. Every other figure agreed:
Alex $34,500 of non-eligible dividends, Sam $10,500, the T3's $24,000 received, $21,000 allocated, $450 net income.

The final return (with the gain at death) shows the premium at $750, the estate's as the rest of that return's tax.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $3,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $450.00 with the gross-up of
  $450.00 taken off ((f)) and $1,500.00 of the charges added back: adjusted taxable income $1,500.00, the minimum amount
  20.5% of it, $307.50, the federal tax $307.50 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $118.17 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $226,000.00 to $225,574.33 at the milestones, toHeirs with it). No other figure moves.
