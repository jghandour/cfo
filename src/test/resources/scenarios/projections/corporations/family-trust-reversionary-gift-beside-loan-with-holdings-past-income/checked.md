# Alex's gift beside Sam's loan, the trust's holdings paying interest out: its payouts pass its income

Worked from the law before the engine ran (2026-11-14). As family-trust-reversionary-gift-beside-loan-with-holdings
(Alex's $50,000 gift and Sam's $50,000 loan at 10% buy OpCo's shares on January 1, 2026; OpCo's non-eligible dividends
$4,000 on June 30 and $4,000 on December 31; the trust pays half each to Alex and to Casey, a dependant born August 1;
Ontario; its own holdings, $100,000 at cost, earning 1% a year, what it keeps invested in them), but the holdings' 1% is
interest, which the trust pays out at the year end, half each (docs/model/trusts.md, Conventions), where that scenario's
foreign income was kept.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 20(1)(c): $50,000 x 10% = $5,000.00 of interest, the trust's deduction; s. 75(2): the gift's shares' half of each
  dividend, $4,000.00, Alex's, except what s. 74.5(13) leaves in a split income ("any amount that is included in
  computing a specified individual's split income").
- The holdings' interest: $1,000.00 on the $100,000 and, on June's $3,000.00 kept, $3,000 x (1.01^(184/365) - 1) =
  $15.09 (the plan's growth convention), $1,015.09, paid out at December 31: Alex $507.545, Casey $507.545.
- s. 104(6)(b) A and s. 104(13)(a) reach only "the part of its income" that became payable, its income before s. 104(6):
  what's paid past it is capital, deducted by no one and no one's income (docs/model/estate-tax.md, Income: payouts past
  the income, each payout but s. 75(2)'s at the one share that leaves the income exactly paid out).
- Casey's December $1,000.00 of the gift's dividend: s. 74.5(13) takes out of s. 75(2) only the amount included in
  Casey's split income, the part of the payout that is of the trust's income under s. 104(13). Were all $1,000.00
  Casey's (out of s. 75(2)), the trust's income would be the loan's shares' $4,000.00 kept, grossed up $4,600.00 (s.
  82(1)(b)), with Casey's $1,000.00 and the $1,015.09 of interest, less the $5,000.00: $1,615.09, short of the $2,015.09
  paid out of it, so only a share of Casey's payout would be income and included, and s. 75(2) would reach the rest:
  Casey's payout can't be wholly out of s. 75(2). Any part of it out of s. 75(2) adds as much to the trust's income as
  to its payouts, so the income stays short and only the share of that part is included: the one consistent figure is
  none of it, Casey's $1,000.00 Alex's under s. 75(2) (docs/model/trusts.md, Payouts past trust income).

## 2026

- s. 75(2), Alex's: June's $1,000.00 paid and $1,000.00 kept (Casey unborn), December's $1,000.00 paid Alex and Casey's
  $1,000.00: $4,000.00, a slip in Alex's name; Alex's T1 line 12010 $4,000.00 actual, $4,600.00 taxable.
- The trust's income before s. 104(6): $4,600.00 + $1,015.09 - $5,000.00 = $615.09, against $1,015.09 of interest paid
  out: the share $615.09 / $1,015.09 = 0.605946..., each beneficiary's $507.545 of it $307.545 income (T3 slip box 26,
  T1 line 13000), $200.00 capital. Alex's $200.00 is cash with no income; Casey's leaves the plan.
- T3: actual dividends $8,000.00, interest $1,015.09, total income $9,015.09; carrying charges $5,000.00; deducted s.
  75(2)'s $4,000.00 and the $615.09 paid out of the income; the gross-up on the $4,000.00 kept, $600.00: net income nil,
  taxable income nil, no regular tax; the minimum tax as the estate income tax calculator works it.
- Sam's T1: line 12100 $5,000.00.

Before the fix the engine booked Alex's $507.545 of interest as income whole, and the T3 took Casey's $1,000.00 as
Casey's split income, out of s. 75(2), the $2,015.09 paid out past the $1,615.09 of income.

## 2027

No dividend; the holdings' interest against $5,000.00 interest: the trust has no income, so all of its payouts are
capital (share nil), none of them anyone's income; the year's non-capital loss is the interest less the holdings'
interest.

## After the engine ran (2026-11-14)

The engine agrees on every figure above for 2026: total income $9,015.09, allocations $4,615.09 (s. 75(2)'s $4,000.00
and $615.09), gross-up $600.00, net and taxable income nil; slips Alex $4,000.00 under s. 75(2), Alex and Casey $307.54
of other income each (half of $615.09 is $307.545 inside, each slip written $307.54, half-even). Alex's T1: line 12010
$4,000.00, line 13000 $307.54, net income $4,907.54; the chequing account takes Sam's $5,000.00, Alex's $2,000.00 paid
under s. 75(2) and Alex's whole $507.54 of interest, $200.00 of it with no income. Its tax $539.18, the minimum tax's
(worked after the engine ran, by s. 127.52(1)(f) and (j)(ii)): adjusted taxable income nil + $2,500.00 (half the
interest) - $600.00 gross-up = $1,900.00, 20.5% = $389.50 federal, Ontario $149.68. 2027 (worked after the engine ran):
the holdings' interest $995.79 (the engine's holdings through the year, not traced), paid out, no slip, the year's
non-capital loss $4,004.21.

2026-11-15, a trust's payouts at the cent: the figures that moved, 2027's TRUST_DEPENDANT_ALLOCATION to Casey $497.90 to
$497.89, the trust's investments a cent more ($100,000.01 in 2026, $94,460.83 in 2027) and familyShares and toHeirs with
them. The holdings' interest is $1,015.086387 in 2026 and $995.791619 in 2027, each halved between the two beneficiaries
with every digit (2027's $497.895810 each); each is now paid to the cent, rounded down so no payout passes the income
(s. 104(6)(b)): $1,015.08 and $995.79, halved as Money.sharedAtTheCent shares them (2027's $497.89 to Casey, the first,
$497.90 to the other), the fractions kept and invested.

2026-11-24, the remainder on the slips (s. 104(6)(b) deducts what became payable, so line 27 is the slips' sum;
docs/model/estate-tax.md), reworked by hand: the $615.09 paid out of the income is $307.545 each; written down, the
slips take $615.08, and the cent left goes by largest remainder, the two fractions and payouts equal, so to the first in
the request's order: Alex's slip $307.54 to $307.55, Casey's $307.54. Line 27 and every figure of the trust's T3 are as
they were (it deducted the $615.09 already). Alex's T1 still reads the share's $307.54 until the projection reads each
allocation's part from the response (the next commit).

2026-11-25, the projection reading each allocation's part (EstateT3Slip.incomePayable), reworked by hand: Alex's T1
reads the slip's $307.55: line 13000 $307.55, net and taxable income $4,907.55, its tax still the minimum tax's $539.18;
the trust, Casey and the cash as before.
