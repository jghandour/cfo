Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(C),
(c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(2.1), (3), (4.1)(a), (5), (5.1), ss. 70(5), 83(2), 84(2), 112(3.2),
152(6)(c), 164(6) and the Taxation Act, 2007 s. 9(21).

`gifts-by-will-two-deaths-in-a-year`'s Alex and Sam (both dying at the end of 2027, the plan's last year; Alex's will
giving $100,000 to charities, Sam's $40,000) with `gifts-by-will-last-death-with-shares`'s HoldCo, Alex's alone ($60,000
of cash, a $40,000 capital dividend account, no cost base, paid-up capital, refundable tax or GRIP). What this scenario
pins is two deaths in one year decided after the run, one with shares: each deceased's gifts go back to their own year
before before the shares at death are worked (docs/model/estates.md, Conventions, Gifts before the shares), and the
shares at death calculator then files both final returns together (the joint filing), each claiming its own of what its
own year before left (s. 118.1(5): a gift by will is its estate's alone, never the couple's pool).

Nothing of one's returns depends on the other's here: married all along with incomes alike and high, neither claims a
spouse amount (s. 118(1)(a): each one's net income is past it) and nothing moves between them, so Alex's gain moves
Sam's returns by nothing. So:

- Alex's returns, gifts and shares are `gifts-by-will-last-death-with-shares`'s, checked there: the year before claims
  $45,323.23 (`giftCarryBacks.p1`, refund $18,185.38), before the shares, on the final return without the gain, which
  leaves $54,676.77 of the $100,000; the way is the 50% solution, its line 100 $30,000.00 (the class's breakpoint, as
  there: re-recorded 2026-12-07 for the line 100 convention, from $30,000.26, the band here $1.143 with the spouse's
  lines), the final return as without the shares (`allowableDonations` $45,304.85, 2027's `marginalRate` 0.45%), the
  T3's non-eligible dividend $30,000 and `donationsClaimed` $9,371.91, its tax $23.29: `sharesEstateTax` and
  `taxOnShares` $23.29, `sharesFinalReturnTax` nil.
- Sam's returns are `gifts-by-will-two-deaths-in-a-year`'s: the final return claims all $40,000 (federal $1,538.41 left,
  Ontario $1,493.26, the $750 premium; 2027's `marginalRate` 31.75%), nothing left to go back (no `giftCarryBacks.p2`),
  Sam's estate's T3 no gifts. Sam holds no shares, so Sam's estate has no shares row.
- Never pooled: Sam's final return, with federal tax left, takes none of Alex's gifts, nor Alex's of Sam's; Alex's year
  before takes none of Sam's.
- The household's returns are as `gifts-by-will-two-deaths-in-a-year`'s (HoldCo pays nothing before the deaths), so its
  end of the plan is that scenario's $549,925.31; Alex's estate adds the shares' $60,000 less the T3's $23.29 and pays
  the probate and its $100,000 gift, Sam's its $40,000.

Compared with the engine's figures after it ran (2026-12-06): every figure above as worked. Alex's probate, $7,260, read
from it (the shares are outside the probated will, as in `gifts-by-will-last-death-with-shares`): `afterTaxEstate` and
`toHeirs` $549,925.31 + $60,000 − $23.29 − $7,260 − $140,000 = $462,642.02, as the engine's.
