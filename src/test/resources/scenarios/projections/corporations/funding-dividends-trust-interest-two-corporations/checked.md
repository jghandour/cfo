# A trust owing interest, two corporations' funding dividends to it on one day: the first drawn first

Worked from the law before the engine ran (2026-11-11). Alex and Sam (born 1966, retired, no other income, marrying
January 1, 2027, so in 2026 no spouses and Sam no designated person in respect of Alex, s. 74.5(5); one household, so
not at arm's length: the plan's reading, docs/model/trusts.md) spend $40,000 on January 1, 2026, drawing HoldCo's GRIP
($10,000, eligible) and then SideCo's non-eligible dividends. Each corporation's 100 common shares are held 50 by Alex
and 50 by the family trust (created January 1, 2026, Sam its only beneficiary); neither carries on a business (no TOSI).
The trust bought its HoldCo shares with $100,000 Alex lent it at 1% and its SideCo shares with $100,000 lent at 3% by
someone outside the plan, both January 1, interest paid December 31. Both live through 2027; only 2026 is checked.

## The interest

$1,000.00 to Alex and $3,000.00 to the other lender (simple, 365/365), deducted (s. 20(1)(c), T3 line 15); Alex includes
his (s. 12(1)(c), line 12100). The trust keeps $4,000 back out of its taxable dividends in date order (s. 104(6)(b)
deducts only what's payable; docs/model/trusts.md, Conventions), two corporations' draws on one day in the order drawn:
HoldCo's, first in the funding order, then SideCo's.

## The dividends (January 1)

- HoldCo: its $10,000 GRIP, eligible, paid on the shares alike (OBCA s. 22(6)): $5,000 to Alex, $5,000 to the trust,
  which keeps $4,000 of it back and pays $1,000 on to Sam.
- SideCo: S, non-eligible, S/2 to Alex and S/2 to the trust, paid on whole to Sam. The household: $5,000 + $1,000 + S =
  $40,000, so S = $34,000.
- HoldCo's cash $490,000, its GRIP nil; SideCo's cash $466,000.

## s. 56(4.1)

Alex lent to the trust, Sam is beneficially interested in it, 1% is under the prescribed rate when the loan was made
(3%, so neither s. 56(4.2) nor s. 74.5(2)), and one of the loan's main reasons was to have its income taxed in Sam's
hands (`mainReasons` left true): Sam's income from the property it bought (the HoldCo shares), the $1,000 eligible
payout, is Alex's ((c)(i)); not split income, nor s. 74.1's or s. 75(2)'s. Sam's SideCo payout is Sam's (its lender is
outside the plan).

## The trust's 2026 T3

Eligible dividends $5,000.00 (taxable $6,900.00), non-eligible $17,000.00 (taxable $19,550.00); carrying charges
$4,000.00; allocations: Alex's slip, eligible $1,000.00 (taxable $1,380.00); Sam's, other than eligible $17,000.00
(taxable $19,550.00). The $4,000 kept is eligible, $5,520.00 taxable: net and taxable income $1,520.00. Federal 33% x
$1,520 = $501.60 less the eligible dividend tax credit 15.0198% x $5,520 = $829.09: nil; Ontario 20.53% x $1,520 =
$312.06 less 10% x $5,520 = $552.00: nil.

## The 2026 T1s

- Alex: eligible $6,000 actual ($5,000 from HoldCo, $1,000 by s. 56(4.1)), $8,280 taxable; non-eligible $17,000, $19,550
  taxable; interest $1,000. Taxable income $28,830.00.
- Sam: non-eligible $17,000 through the trust, $19,550.00 taxable.

The engine agreed with every figure above. First run without the union (2026-11-11), the plan took Alex and Sam for a
couple (two taxpayers are one whenever no union says otherwise, docs/model/projection.md), so s. 74.3 weighed the year
instead (the lesser of Sam's $18,000 of payouts and the HoldCo shares' $5,000 less the loan's $1,000 of interest: $4,000
Alex's); the union starting 2027 is the fact this check meant.

Before the fix, the T3 took the two draws alike (the household's side as drawn): HoldCo's payout $5,000 x
$18,000/$22,000 = $4,090.91, so Alex's slip $4,090.91 eligible where the T1 has $1,000, Sam's $13,909.09, the trust's
net income $809.09 where $1,520.00.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $4,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $1,520.00 with the gross-up of
  $1,520.00 taken off ((f)) and $2,000.00 of the charges added back: adjusted taxable income $2,000.00, the minimum
  amount 20.5% of it, $410.00, the federal tax $410.00 (s. 127.5), its additional tax carried over (s. 120.2(3));
  Ontario's additional tax $157.56 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on
  that).
- 2027: carrying charges $4,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $600.00 with the gross-up of
  $600.00 taken off ((f)) and $2,000.00 of the charges added back: adjusted taxable income $2,000.00, the minimum amount
  20.5% of it, $410.00, the federal tax $410.00 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $157.56 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $456,318.19 to $455,183.07 at the milestones, toHeirs with it). Paid from cash the interest also needs, it leaves the
  trust short in 2027: TRUST_CASH_SHORT, $567.56. No other figure moves.

## 2026-11-15: worked again from the request, the interest kept back alike and the trust's cash at the cent

Three changes move 2026: a day's receipts share the interest the trust keeps back alike, where the first drawn bore it
first (the TrustPaying design's question 2: s. 104(6)(b) caps only the year's deduction, so the day's order is a
convention; the title's "first drawn first" is no longer the engine's); a payer's dividends of a day are one payment at
the cent, rounded down, and the draw is the least meeting the need; a slip's taxable boxes are grossed up from its
actual boxes at the cent.
- The draws: HoldCo's $10,000 GRIP as before, $5,000 each. The household now gets $5,000 + S/2 + what the trust pays on,
  which with the interest kept back alike is about $40,000 − a cent at S = $34,000, so the least S meeting $40,000 on
  shares paid alike is $34,000.02: $17,000.01 to Alex and to the trust. SideCo's cash $465,999.98.
- The trust's receipts, January 1: $5,000.00 eligible (HoldCo) and $17,000.01 non-eligible (SideCo), $22,000.01. The
  $4,000 of interest kept back alike: $4,000 x 5,000/22,000.01 = $909.0905 out of HoldCo's, $3,090.9095 out of SideCo's.
  Paid on to Sam, each rounded down at the cent: $4,090.90 eligible and $13,909.10 non-eligible, $18,000.00. Kept
  $4,000.01: $909.10 eligible, $3,090.91 non-eligible; the trust's cash after the interest $0.01.
- s. 56(4.1)(c)(i): Sam's income from the HoldCo shares Alex's loan bought is Alex's, the property's income for the year
  (HoldCo's $5,000 less that loan's $1,000 of interest, s. 20(1)(c): $4,000) of the trust's income from HoldCo's
  dividends net of what's kept back ($4,090.9095): $4,090.90 x 4,000/4,090.9095 = $3,999.99 Alex's, $90.91 Sam's.
- The T3: actual dividends $22,000.01; allocations $18,000.00 (Sam: eligible $90.91, taxable 1.38 x $90.91 = $125.46,
  non-eligible $13,909.10, taxable $15,995.47; Alex by s. 56(4.1): eligible $3,999.99, taxable $5,519.99). Kept eligible
  $909.10 (taxable $1,254.56) and non-eligible $3,090.91 (taxable $3,554.55): gross-up $345.458 + $463.6365 = $809.09;
  net income $4,000.01 + $809.09 − $4,000.00 carrying charges = $809.10. Federal 33% x $809.10 = $267.00 less the
  dividend tax credits (15.0198% x $1,254.56 + 9.0301% x $3,554.55 = $188.43 + $320.98 = $509.41): nil. Ontario 20.53% x
  $809.10 = $166.11 less 10% x $1,254.56 + 2.9863% x $3,554.55 = $125.46 + $106.15 = $231.61: nil. Minimum tax: $809.10
  − $809.09 + $2,000.00 (half the charges, s. 127.52(1)(j)(ii)) = $2,000.01 adjusted taxable income.
- Alex's T1: eligible $5,000 + $3,999.99 = $8,999.99 (taxable $12,419.99), non-eligible $17,000.01 (taxable $19,550.01),
  interest $1,000: taxable income $32,970.00 (was $28,830.00). Sam's: eligible $90.91, non-eligible $13,909.10, taxable
  income $16,120.92 (was $19,550.00). Their income tax is nil, the credits past it; Alex's health premium is still
  $300.00 (taxable income between $25,000 and $36,000, Taxation Act, 2007 s. 24), Sam's nil.
- The household's cash: $5,000 + $17,000.01 + $18,000.00 = $40,000.01 in, $40,000 of living out, Alex's $1,000 of
  interest in December: chequing $1,000.01, the cent past the need held.
- The $31.99 in 2027: the couple's 2026 family net income is $32,970.00 + $16,120.92 = $49,090.92, $710.92 more than
  $48,380.00. 2027 pays the July and October quarters of the credits on 2026's income, half a year: the GST/HST credit
  loses 5% x $710.92 / 2 = $17.77 ($396.30 → $378.53), Ontario's sales tax credit 4% x $710.92 / 2 = $14.22 ($136.58 →
  $122.36), $31.99 in all; with 2026's held cent, the 2027 chequing $1,215.03 → $1,183.05 and Alex's estate $1,532.88 →
  $1,500.90. The trust's 2027 shortfall is a cent less ($567.56 → $567.55), the cent it kept in 2026.

The engine agrees with every figure above.

2026-11-15, the designations at the cent (s. 104(19)(a)(i): each type a beneficiary's for the year, rounded down; the
rest paid undesignated, box 26, s. 104(13)(a)), the trust's T3 and the household's T1 alike: Sam's eligible part
$4,090.90 x 90.9095/4,090.9095 = $90.90929 is designated $90.90 (was $90.91, half up), box 26 $0.00929 ($0.01 shown,
Sam's other income); Alex's s. 56(4.1) part $3,999.99071, $3,999.99, its $0.00071 in box 26. Sam's slip's taxable
eligible 1.38 x $90.90 = $125.44 (was $125.46), the T1's taxable dividends $16,120.91 (was $16,120.92), his taxable
income $16,120.92 unchanged. The trust keeps $909.11 of eligible dividends: gross-up $809.10 (was $809.09), net and
taxable income $809.11 (was $809.10), federal tax before credits $267.01 (was $267.00), its tax nil still. Nothing else
moved.
