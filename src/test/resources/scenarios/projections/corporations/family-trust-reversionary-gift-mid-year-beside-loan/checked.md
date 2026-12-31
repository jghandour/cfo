# Alex's gift made between two dividends beside Sam's loan: s. 75(2) reaches only the later dividend

Worked from the law before the engine ran (2026-11-14; first worked in
family-trust-reversionary-gift-beside-loan-by-dividend's checked.md). Alex and Sam, spouses, both born 1970, retired, no
other income (the plan runs 2026 and 2027). Sam lends the family trust $50,000 at 4% on January 1, 2026, interest paid
each year; Alex gives it $50,000 on July 1, 2026; between them they bought OpCo's common shares, half each. Its
beneficiaries are Alex (a capital interest, left out, true: the gift's shares may revert to Alex, s. 75(2)(a)(i)) and
Casey, Alex and Sam's child born August 1, 2026, a dependant; SHARES pays each half of what it pays out, what's not
payable kept. OpCo, with $20,000 of cash, pays non-eligible dividends of $10,000 on June 30 and $10,000 on December
31, 2026. Ontario.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 20(1)(c): $50,000 x 4% = $2,000.00 of interest, the trust's deduction, Sam's income (s. 12(1)(c)); 4% is over the
  3% prescribed rate and paid, so s. 74.5(2) and s. 56(4.2) leave the loan out of s. 74.1, s. 74.3 and s. 56(4.1).
- s. 75(2): "any income ... from the property" is Alex's while the trust holds the gift's shares on its terms: from July
  1 only. June's dividend is no income from the gift's property.
- The interest is the loan's shares' expense, kept back out of the part s. 75(2) doesn't reach (s. 104(6)(b);
  docs/model/trusts.md, Conventions), in date order: all of it out of June's dividend.
- s. 74.5(13): Casey's payout is split income (a dependant's), so s. 75(2) leaves it Casey's.

## 2026

- June 30: the loan's shares' $10,000.00, less the $2,000.00 of interest, $8,000.00: Alex $4,000.00 (s. 104(13)),
  $4,000.00 kept (Casey unborn, not payable). s. 75(2) reaches none of it.
- December 31: the gift's half, $5,000.00, and the loan's, $5,000.00 (the interest used up): Alex $5,000.00, of which
  the gift's half, $2,500.00, is Alex's by s. 75(2), the rest $2,500.00 under s. 104(13); Casey $5,000.00, split income,
  Casey's, leaving the plan.
- s. 75(2) in 2026: $2,500.00 (the gift's $5,000.00 less Casey's $2,500.00 of it). The year's measure would have given
  the gift 5,000/18,000 of every part, $3,611.11, $1,111.11 of it from shares the gift hadn't yet bought.
- T3 slips: Alex $6,500.00 (s. 104(13): June's $4,000.00, December's $2,500.00) and $2,500.00 (s. 75(2), deemed income
  of the person); Casey $5,000.00. The trust keeps $6,000.00 of actual dividends (June's $4,000.00 and the $2,000.00
  that paid the interest): s. 75(2)'s $2,500.00 comes off whole outside s. 104(6), the $11,500.00 paid Alex and Casey
  otherwise under s. 104(6), so net income is $20,000.00 - $2,000.00 - $14,000.00 + $900.00 gross-up ($6,000.00 x 15%) =
  $4,900.00, taxed at the top rate (s. 122(1)); its tax is read from the engine.
- Alex's T1: line 12010 $9,000.00 actual ($6,500.00 + $2,500.00), $10,350.00 taxable; under the basic personal amount,
  tax nil. Sam's: line 12100 $2,000.00; tax nil.

## After the engine ran (2026-11-14)

The engine agrees on every figure above. OpCo's cash was first $10,000 (the by-dividend scenario's), so December's
dividend wasn't paid (OBCA s. 38(3), DIVIDENDS_NOT_PAID); it was raised to $20,000 and the plan run again. The T3's tax,
read from the engine: $1,793.84 ($993.92 federal: 33% of $4,900.00 less the $623.08 credit), paid in 2027 out of the
$4,000.00 the trust ends 2026 with.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $2,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $4,900.00 with the gross-up of
  $900.00 taken off ((f)) and $1,000.00 of the charges added back: adjusted taxable income $5,000.00, the minimum amount
  20.5% of it, $1,025.00, the federal tax $1,025.00 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $11.94 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $206.16 to $163.14 at the milestones, toHeirs with it). No other figure moves.
