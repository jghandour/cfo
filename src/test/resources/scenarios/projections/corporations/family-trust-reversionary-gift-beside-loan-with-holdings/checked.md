# Alex's gift beside Sam's loan, the interest past the loan's shares' grossed-up dividends but not with the trust's holdings' income: the trust has income

Worked from the law before the engine ran (2026-11-14). As family-trust-reversionary-gift-beside-loan-within-gross-up
(Alex's $50,000 gift and Sam's $50,000 loan at 10% buy OpCo's shares on January 1, 2026; the trust pays half each to
Alex and to Casey, a dependant born August 1; Ontario), but OpCo's non-eligible dividends $4,000 on June 30 and $4,000
on December 31, and the trust holds investments of its own from its creation: $100,000 at cost, earning 1% a year, all
of it foreign income with no foreign tax, which it keeps (a trust pays out its holdings' interest, dividends and gains,
not their foreign income: docs/model/trusts.md, Conventions), and in which what it keeps is invested.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 20(1)(c): $50,000 x 10% = $5,000.00 of interest, the trust's deduction (s. 74.5(2) and s. 56(4.2) leave the loan
  out: over the prescribed rate, paid).
- s. 75(2): the gift's shares' half of each dividend, $4,000.00 in all, is Alex's, with no expense of its own, except
  what s. 74.5(13) leaves in a split income.
- The trust's own income besides what s. 75(2) reaches, the s. 3 amount: the loan's shares' $4,000.00 of dividends, kept
  back for the interest, grossed up $4,600.00 (s. 82(1)(b)); its holdings' foreign income (s. 12(1)(k)): $1,000.00 on
  the $100,000 for the year, and on June's $3,000.00 kept (the gift's $1,000.00 Casey isn't yet born to be paid and the
  loan's $2,000.00 kept back for the interest) from June 30 to December 31, $3,000 x (1.01^(184/365) - 1) = $15.09,
  $1,015.09 (the plan's growth convention, docs/model/projection.md); less the $5,000.00: $615.09, income. Without the
  holdings it would be $4,600.00 - $5,000.00 = -$400.00, a loss: the comparison this scenario is for.
- s. 104(13)(a), (6)(b): the trust has income, so a beneficiary's payout of it is included in their income; Casey's, a
  minor's dividend through a trust, is split income (s. 120.4(1) "split income" (a)(i), through s. 104(19)), and s.
  74.5(13) leaves it Casey's (s. 75(2) doesn't apply "to any amount that is included in computing a specified
  individual's split income"). The trust's income with Casey's $1,000.00: $1,615.09, more than the $1,000.00 that became
  payable out of it (A of s. 104(6)(b) is "the part of its income ... that became payable", s. 104(13)(a) "such part of
  the amount that ... would be the trust's income ... as became payable", both within the income: here all of Casey's
  $1,000.00). The foreign income is kept, none of it payable.

## The kept-back convention (docs/model/trusts.md, Conventions)

The interest comes out of the loan's shares' part of each dividend in date order: June's $2,000.00 and December's
$2,000.00, $1,000.00 of it left for the trust's cash.

## 2026

- June 30: the gift's $2,000.00 paid out or kept: Alex $1,000.00, $1,000.00 kept (Casey unborn). Both Alex's (s. 75(2));
  Alex's payout not split income, as in the -within-gross-up scenario.
- December 31: the gift's $2,000.00: Alex $1,000.00, Alex's (s. 75(2)); Casey $1,000.00, split income, Casey's (s.
  104(13), s. 74.5(13)).
- s. 75(2) in all: $3,000.00, a slip in Alex's name; a s. 104(13) slip to Casey, $1,000.00.
- T3: actual dividends $8,000.00, foreign income $1,015.09, total income $9,015.09; carrying charges $5,000.00; s.
  75(2)'s $3,000.00 and Casey's $1,000.00 deducted; the gross-up on the $4,000.00 kept, $600.00: net income $615.09,
  taxable income $615.09; its tax the estate income tax calculator's on those lines (federal 33% x $615.09 = $202.98
  under the $415.38 non-eligible dividend credit, 9/13 x $600.00; no foreign tax to credit; the minimum tax as that
  calculator works it).
- Alex's T1: line 12010 $3,000.00 actual, $3,450.00 taxable; tax nil. Sam's: line 12100 $5,000.00, tax nil. Casey's
  $1,000.00 leaves the plan, Casey's (TRUST_DEPENDANT_ALLOCATION).

Before the fix the engine left the holdings out of the test: the interest past the $4,600.00, no income, so Casey's
$1,000.00 Alex's too (s. 75(2) $4,000.00), and the T3 would still show the trust's $615.09 of income.

## 2027

No dividend; $5,000.00 interest against the holdings' foreign income for the year: the trust's own income a loss, its T3
the year's non-capital loss; Sam line 12100 $5,000.00.

## After the engine ran (2026-11-14)

The engine agrees on every figure above: foreign income $1,015.09, the slips (Alex $3,000.00 under s. 75(2), Casey
$1,000.00), net and taxable income $615.09. Its tax $4.28, the minimum tax's: adjusted taxable income $15.09 (the
taxable income less the $600.00 gross-up, s. 127.52(1)(f)) at 20.5%, $3.09 federal, over the regular tax nil, carried
forward; Ontario's $1.19. The first trust round has no holdings' income yet found, so it gives Casey's $1,000.00 to
Alex; the next, with that round's $1,015.09, settles it (read from the code, not traced). 2027: foreign income
$1,009.98, the year's non-capital loss $3,990.02.

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked after the engine ran, by the rule: only half of the $5,000.00 interest on the loan (s. 20(1)(c)) is deducted for
the minimum tax, so adjusted taxable income is $15.09 + $2,500.00 = $2,515.09; the minimum amount 20.5%, $515.59 federal
over the regular tax nil, carried forward; Ontario 5.05/20.5 of it, $127.01, and 56% on that, $198.14; $713.73 in all,
paid the next year, so the totals' trustTax and the milestone's familyShares and toHeirs fall by it with the cash it
would have earned. The slips and net income don't move.
