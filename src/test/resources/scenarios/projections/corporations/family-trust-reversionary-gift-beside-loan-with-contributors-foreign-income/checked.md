# Alex's gift beside Sam's loan, the trust funded too from Alex's account: its foreign income Alex's, none of the trust's income, so the trust has income

Worked from the law before the engine ran (2026-11-14). Alex and Sam (born January 1, 1970, spouses since 2000); Casey,
their child, born January 1, 2015, a dependant. On January 1, 2026 Alex's $50,000 gift and Sam's $50,000 loan at 10% buy
OpCo's shares for a family trust, and Alex gives it the holdings of a NON_REGISTERED account, $100,000 at a $100,000
cost base, its total return nil, 1% a year of it foreign income with no foreign tax, reinvested. The trust's
beneficiaries are Alex (a capital interest, the default) and Casey, paid half each (SHARES). OpCo pays one non-eligible
dividend, $8,800 on December 31, 2026. Ontario, inflation nil. ITA s. 3, 20(1)(c), 69(1)(b)(ii), (c), 74.5(13), 75(2),
82(1)(b), 104(6), (13), (19), 120.4(1), read in src/test/resources/law/.

What this is for: the trust's other income in the no-income test (TrustYear.otherIncome) is its own income, none of what
s. 75(2) makes Alex's. Alex's foreign income is on Alex's slip but not among the trust's own lines; taking it off them
again (before 491135b3c) put the trust's income $1,000.00 short, past the interest, and so gave Casey's payout to Alex.

## The law read

- The account's gift: at its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii), (c)): no gain. Alex is a capital
  beneficiary, so s. 75(2)(a)(i) makes the holdings' income Alex's while Alex lives, resident; the gift's OpCo shares'
  income too.
- s. 20(1)(c): $50,000 x 10% = $5,000.00 of interest, the trust's deduction (s. 74.5(2) and s. 56(4.2) leave the loan
  out: over the prescribed rate, paid).
- The holdings' foreign income for 2026: 1% of $100,000, $1,000.00, all from the property (the property is all they are
  until it's reinvested at the year's end), so Alex's (s. 75(2)); kept (a trust pays out its holdings' interest,
  dividends and gains, not their foreign income: docs/model/trusts.md, Conventions); none of the trust's income.
- OpCo's dividend: the gift's shares' half, $4,400.00, s. 75(2)'s, except what s. 74.5(13) leaves in a split income; the
  loan's shares' half, $4,400.00, the trust's own.
- The interest is kept back out of the loan's shares' part (the kept-back convention, docs/model/trusts.md): all
  $4,400.00 of it kept, $600.00 of the interest past it.
- The trust's own income besides what s. 75(2) reaches, its s. 3 amount: the loan's shares' $4,400.00 grossed up
  $5,060.00 (s. 82(1)(b)), less the $5,000.00 of interest: $60.00, income. With Alex's $1,000.00 taken off it too, it
  would be -$940.00, a loss: the comparison this scenario is for.
- s. 104(13)(a), (6)(b): the trust has income, so Casey's payout of the gift's shares' dividend is included in Casey's
  income, split income (s. 120.4(1) "split income" (a)(i), through s. 104(19)), and s. 74.5(13) leaves it Casey's. The
  trust's income before s. 104(6), Casey's $2,200.00 in it: $2,260.00, more than the $2,200.00 payable out of it, so all
  of it is income.

## 2026

- December 31: the gift's $4,400.00: Alex $2,200.00, Alex's (s. 75(2)); Casey $2,200.00, split income, Casey's (s.
  104(13), s. 74.5(13)). The loan's $4,400.00 kept.
- s. 75(2) in all: a slip in Alex's name, $2,200.00 of non-eligible dividends and $1,000.00 of foreign income; a s.
  104(13) slip to Casey, $2,200.00 of non-eligible dividends.
- T3: actual dividends $8,800.00, no foreign income of its own, total income $8,800.00; carrying charges $5,000.00;
  Alex's $2,200.00 and Casey's $2,200.00 deducted; the gross-up on the $4,400.00 kept, $660.00: net income $60.00,
  taxable income $60.00; its regular tax nil (federal 33% x $60.00 = $19.80 under the $456.92 dividend credit, 9/13 x
  $660.00); its minimum tax the estate income tax calculator's.
- Alex's T1: line 12010 $2,200.00 actual, $2,530.00 taxable; foreign income $1,000.00. Sam's: line 12100 $5,000.00.
  Casey's $2,200.00 leaves the plan, Casey's (TRUST_DEPENDANT_ALLOCATION).
- The holdings at the year's end: $100,000, their cost $101,000.

## After the engine ran (2026-11-14)

The engine agrees on what this scenario is for: the trust has income, so Casey's $2,200.00 is Casey's (a s. 104(13)
slip, TRUST_DEPENDANT_ALLOCATION $2,200.00), and Alex's s. 75(2) slip has $2,200.00 of non-eligible dividends. Its
regular tax nil (federal $19.81 under the $456.92 credit); the minimum tax: adjusted taxable income $1,900.03 (the
taxable income less the $660.00 gross-up, s. 127.52(1)(f), plus half the $5,000.00 interest, (j)(ii)) at 20.5%, $389.51
federal, carried forward, Ontario's $149.68. The investments at the year's end $99,400: the $600.00 of interest past the
kept $4,400.00 sold out of them.

One difference, not settled: the holdings' foreign income is $999.96 on Alex's slip and $0.03 the trust's (foreign
investment income $0.03, total income $8,800.03, net and taxable income $60.03), where the check above has $1,000.00,
all Alex's. Four cents, and nothing this scenario tests turns on it; recorded on docs/roadmap.md (Spousal attribution,
unconfirmed) to be traced. Re-record this scenario when it's settled.

## Settled (2026-11-14): the engine is right, the check above wasn't

Traced in TrustInvestments: the four cents are the check's, not the engine's. Two things the check above left out:
- A holding's yields are booked on each period's last day, the periods between the trust's moves
  (docs/model/projection.md, Investment income and gains). The trust's one move is December 31's sale for the interest,
  so January 1 to December 30's foreign income, 1% x 364/365 of $100,000, $997.26, is booked on December 30 and
  reinvested, not at the year's end; and the sale of $600.00 comes before December 31's income, which is on the $99,400
  left: $99,400 x 1% / 365, $2.72. The year's foreign income is $999.99, not $1,000.00.
- What the reinvested $997.26 buys isn't the property or property substituted for it: income received is no disposition
  or exchange of the property (s. 248(5)(a); (b) reaches only a stock dividend), so the units it buys are the trust's
  own, and their income is too (docs/model/trusts.md, Reversionary trusts). From December 30 the holdings are $99,002.74
  of the $100,000 (their value unchanged, the total return nil), a share of 0.990027; the sale takes each part by its
  share. December 31's $2.72: $2.70 Alex's, $0.03 the trust's (each rounded to the cent).

So Alex's slip has $997.26 + $2.70 = $999.96 of foreign income and the trust's T3 $0.03 (foreign investment income;
total income $8,800.03, net and taxable income $60.03), as the engine has them. Nothing this scenario is for moves: the
trust has income either way. The response is unchanged.
