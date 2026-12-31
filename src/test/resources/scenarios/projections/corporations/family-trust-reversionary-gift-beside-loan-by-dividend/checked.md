# Alex's gift beside Sam's loan, two dividends, Casey born between them: s. 75(2) measured by dividend

Worked from the law before the engine ran (2026-11-14, the roadmap's Spousal attribution entry on s. 75(2) by dividend).
Alex and Sam, spouses, both born 1970, retired, no other income (the plan runs 2026 and 2027). On January 1, 2026 the
family trust subscribes for all of OpCo's common shares with $100,000: $50,000 Alex's gift, $50,000 Sam's loan at 4%,
interest paid each year. Its beneficiaries are Alex (a capital interest, left out, true: the gift's shares may revert to
Alex, s. 75(2)(a)(i)) and Casey, Alex and Sam's child born August 1, 2026, a dependant. The allocation pays each half of
what it pays out (SHARES), what's not payable kept. OpCo pays non-eligible dividends of $2,000 on June 30 and $6,000 on
December 31, 2026. Ontario.

## The law read (src/test/resources/law/ita-2026-11-29.txt)

- s. 75(2): "any income ... from the property or from property substituted for the property" is deemed the contributor's
  while they exist and are resident in Canada. The gift's shares (substituted for the $50,000, s. 248(5)) earn half of
  each dividend; the income from them is that half, with no expense of its own.
- s. 20(1)(c): the loan's interest is the expense of the shares the borrowed money bought, deducted by the trust (T3
  line 15); it is no expense of the gift's shares, so it never reduces what s. 75(2) deems.
- s. 74.5(13): s. 75(2) doesn't apply "to any amount that is included in computing a specified individual's split
  income". Casey's payouts, a minor's dividends through a trust, are split income (s. 120.4(1) "split income" (a)(i),
  through s. 104(19)), so the part of them from the gift's shares stays Casey's.
- s. 104(6)(b), (13), (24): the trust deducts, and each beneficiary includes, the part of its income (determined without
  s. 104(6)) payable in the year to them (paid the day the trust receives each dividend). What s. 75(2) deems the
  contributor's isn't the trust's income, so it is outside A, and the trust's income left for s. 104(6)(b) is its total
  less the interest less what s. 75(2) takes.

## The kept-back convention (docs/model/trusts.md, Conventions)

The trust keeps back the year's interest to pay Sam out of the loan's shares' part of each dividend, in date order, and
pays out the rest. Kept back out of the gift's part instead, the gift's income would still be deemed Alex's (the
interest is not its expense), while the cash it gave went to Sam: what's paid out and what's deemed would add to more
than the trust's income, and s. 104(6)(b) would deduct only what's left of it.

## The loan's interest

$50,000 x 4% x 365/365 = $2,000.00, paid December 31 (s. 20(1)(c) for the trust, s. 12(1)(c) for Sam, T1 line 12100). 4%
is over the 3% prescribed rate when it was made (Reg. 4301(c)) and the interest is paid, so s. 74.5(2) and s. 56(4.2)
leave the loan out of s. 74.3 and s. 56(4.1).

## June 30: $2,000

- The gift's shares' half, $1,000.00; the loan's shares' half, $1,000.00, all kept back for the interest ($1,000.00 of
  it left).
- The trust's income from the dividend paid out or kept: $1,000.00, all from the gift's shares. Alex is paid half,
  $500.00; Casey isn't born, so the other $500.00 is kept.
- s. 75(2): the whole $1,000.00 is from the gift's shares, none of it split income: Alex's $500.00 paid and the $500.00
  kept are both Alex's income (the kept part income no money comes with).

## December 31: $6,000

- The gift's shares' half, $3,000.00; the loan's shares' half, $3,000.00 less the $1,000.00 of interest left, $2,000.00.
  The trust's income from it: $5,000.00, the gift's 3/5.
- Paid: Alex $2,500.00, Casey $2,500.00.
- s. 75(2): of Alex's $2,500.00, the gift's 3/5, $1,500.00, is Alex's by s. 75(2), the other $1,000.00 Alex's as a
  beneficiary (s. 104(13)). Casey's $2,500.00 is split income: s. 74.5(13) leaves it Casey's, the gift's $1,500.00 of it
  included.

## 2026 in total

- What s. 75(2) deems Alex's: $500.00 + $500.00 + $1,500.00 = $2,500.00, the gift's $4,000.00 of income less the
  $1,500.00 of it in Casey's split income.
- The trust's income: $8,000.00 less $2,000.00 interest = $6,000.00 = s. 75(2)'s $2,500.00 + Alex's $1,000.00 + Casey's
  $2,500.00 under s. 104(13). The books hold: s. 104(6)(b)'s A, $3,500.00, is all of the trust's income left.
- T3: total income $8,000.00 actual; carrying charges $2,000.00; the s. 75(2) income on a slip in Alex's name,
  $2,500.00; slips to Alex $1,000.00 and Casey $2,500.00; nothing of its own kept: net income nil, tax nil.
- The trust's cash at the year end: $8,000.00 received less $5,500.00 paid out less $2,000.00 interest = $500.00 (June's
  kept part).
- Alex's T1: line 12010 $3,500.00 actual, $4,025.00 taxable; under the basic personal amount, tax nil. Sam's: line 12100
  $2,000.00; tax nil. Casey's $2,500.00 leaves the plan (a dependant's payout, TRUST_DEPENDANT_ALLOCATION).

Measured for the year, as the engine did before this fix: the June dividend kept back whole for the interest (nothing
paid or kept of it), December's $6,000.00 paid $3,000.00 to each, the gift's share of the year 4,000/6,000; Alex's
$3,000.00 x 2/3 = $2,000.00 deemed. On those payouts the law would deem $2,500.00 (June's $1,000.00 from the gift, kept
to pay Sam, still Alex's), $500.00 more than the trust's $6,000.00 leaves once $3,000.00 is paid to each.

With Casey alive all year (the roadmap's case) the June payouts are $500.00 each, Casey's split: s. 75(2) deems $500.00
+ $1,500.00 = $2,000.00, as the year's measure gave; only which dividend pays what moves.

## 2027

No dividend; the $2,000.00 interest takes the trust's $500.00 and leaves it $1,500.00 short (TRUST_CASH_SHORT), its T3 a
$2,000.00 non-capital loss, tax nil; Sam line 12100 $2,000.00, tax nil.

## A gift made between the dividends (worked here; its own scenario with the fix)

Sam lends $50,000 at 4% on January 1, 2026, buying all of OpCo's shares; Alex gives $50,000 on July 1, buying as many
again. Dividends of $10,000 on June 30 and December 31; the same SHARES allocation, Casey born August 1.
- June 30: no gift yet; the loan's shares' $10,000 less the $2,000.00 interest, $8,000.00: Alex $4,000.00, $4,000.00
  kept. s. 75(2) reaches none of it (no property of Alex's held).
- December 31: the gift's half, $5,000.00, the loan's $5,000.00 (the interest used up): Alex $5,000.00, the gift's half,
  $2,500.00, Alex's by s. 75(2); Casey $5,000.00, split income, Casey's.
- s. 75(2) in 2026: $2,500.00, the gift's $5,000.00 less Casey's $2,500.00 of it. The year's measure gave the gift
  5,000/18,000 of every part: Alex's June $4,000.00 and the June kept $4,000.00 each $1,111.11, December's $1,388.89,
  $3,611.11 in all, $1,111.11 of it income from shares the gift hadn't yet bought.

## After the engine ran (2026-11-14)

Before the fix the engine gave the year's measure above: nothing paid or kept of June's dividend, December's $3,000.00
to each; Alex's slips $1,000.00 (s. 104(13)) and $2,000.00 (s. 75(2)), Casey's $3,000.00, the trust's 2027 cash
$2,000.00 short. With the fix it agrees on the slips (Alex $1,000.00 and $2,500.00, Casey $2,500.00), the dependant's
$2,500.00 and 2027's $1,500.00 short. One figure above was wrong: the T3's net income is $300.00, not nil, the gross-up
on the $2,000.00 of dividends that paid the interest (allocated to no one, so the trust's, s. 82(1)(b)), as in
family-trust-reversionary-gift-beside-loan; its tax nil still (federal $99.00 less the $207.69 credit, Ontario under its
credit).

## 2026-11-14: the minimum tax deducts half the trust's interest (s. 127.52(1)(j)(ii))

Worked from the law after the engine ran, each figure checked by hand against the Act: s. 127.52(1)(j)(ii) deducts, for
the minimum tax, only half of what s. 20(1)(c) deducts on money borrowed to earn income from property, so the trust's
adjusted taxable income adds half its interest back (before, it was deducted whole).
- 2026: carrying charges $2,000.00, of which s. 127.52(1)(j)(ii) deducts half; net income $300.00 with the gross-up of
  $300.00 taken off ((f)) and $1,000.00 of the charges added back: adjusted taxable income $1,000.00, the minimum amount
  20.5% of it, $205.00, the federal tax $205.00 (s. 127.5), its additional tax carried over (s. 120.2(3)); Ontario's
  additional tax $78.78 (Taxation Act, 2007 s. 19.2(3.1), (6): the federal excess x 5.05/20.5, and 56% on that).
- The trust pays that tax the next year: its cash, the totals' trustTax and the heirs' figures move by it (familyShares
  $500.00 to $216.22 at the milestones, toHeirs with it). No other figure moves.
