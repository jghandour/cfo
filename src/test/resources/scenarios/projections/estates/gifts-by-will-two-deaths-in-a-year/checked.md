Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(B),
(C), (c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(2.1), (3), (4.1)(a), (5), (5.1), s. 152(6)(c) and the Taxation
Act, 2007 s. 9(21).

`gifts-by-will-carried-back`'s Alex and a spouse, Sam, the same in every way (born July 1, 1961, a $100,000 salary in
each of 2026 and 2027, dying at the end of 2027, the plan's last year), Alex's will giving $100,000 to charities and
Sam's $40,000. What this scenario pins is two deaths in one year, each with a gift by will: each gift is its deceased's
estate's alone (s. 118.1(5)), claimed on their own final return, their own year before and their own estate's T3, never
the couple's pool. Married all along with incomes alike and high, neither claims a spouse amount and nothing moves
between them, so each one's returns before gifts are `gifts-by-will-carried-back`'s Alex's (2027's federal tax before
the gifts $13,108.41, Ontario $5,945.04; 2026's $13,113.74 and $5,946.96, its surtax $25.79, both years' $750 premium).

- Alex: as `gifts-by-will-carried-back`: the final return claims $45,304.85; 2026 claims $45,323.23, a refund of
  $18,185.38 (`giftCarryBacks.p1`); Alex's estate's T3 has no income and claims nothing of the $9,371.92 left (lost).
- Sam: the final return claims all $40,000 (it could use $45,304.85): federal $28 + 29% × $39,800 = $11,570.00 of
  credit, $1,538.41 left; Ontario $10.10 + 11.16% × $39,800 = $4,451.78, $1,493.26 left (under the surtax's threshold);
  with the $750 premium, $3,781.67. Nothing is left, so nothing goes back (no `giftCarryBacks.p2`) and Sam's estate's T3
  has no gifts.
- Never pooled: Sam's final return, with federal tax left, takes none of Alex's $9,371.92, nor Alex's of Sam's.
- Each estate pays its own gift: `afterTaxEstate` (and `toHeirs`) is the household's end of the plan less the probate
  (Alex's: Sam holds nothing) and the $140,000; the estates' rows show `charitableGiftsByWill` $100,000 and $40,000.

Checked against the engine's response after it ran (2026-12-06): every figure above as worked; the household's end of
the plan, $549,925.31, and Alex's probate, $7,260, read from it: `afterTaxEstate` $402,665.31.
