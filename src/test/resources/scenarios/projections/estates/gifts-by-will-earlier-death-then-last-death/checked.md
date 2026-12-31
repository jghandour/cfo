Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(B),
(C), (c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(2.1), (3), (4.1)(a), (5), (5.1), ss. 70(5), 152(6)(c) and the
Taxation Act, 2007 ss. 9(21), 16.

`gifts-carried-back-earlier-death-with-shares`'s Alex (a $100,000 salary to mid-2027, $90,000 given on March 1, 2027,
dying at the end of 2027 with HoldCo, $300,000 of cash and a $200,000 capital dividend account, which no one in the plan
inherits) and Sam, Alex's former partner (their union ended March 1, 2026), with Alex's gift naming Alex its `donor`
(the base leaves it unnamed, which this plan's household, not a couple, can't settle) and three changes to Sam: a
$100,000 salary in 2027 and 2028 (none in 2026, so Alex's 2026 return is as there), dying at the end of 2028, the plan's
last year, and a will giving $60,000 to charities. Two death years are then decided after the run: 2027 (shares no one
in the plan inherits) and 2028 (the last). What this scenario pins is the two decided in order, each one's gifts going
back to its own year before before the shares at death are worked (docs/model/estates.md, Conventions, Gifts before the
shares): 2027's to Alex's 2026, then 2028's to Sam's 2027, the year 2027's decision reworked; and neither's touching the
other's returns (separated, they file apart; Sam has no claim on Alex's gifts, s. 118.1(1) "total charitable gifts").

- Alex: every figure is `gifts-carried-back-earlier-death-with-shares`'s, checked there: 2026 claims $37,380.88
  (`giftCarryBacks.p1`, refund $14,969.95); the way LOSS_CARRY_BACK, 2027's final return with the gain (net income
  $123,873) claims $52,619.12: `sharesFinalReturnTax` $5,361.87, `sharesEstateTax` $16,452.45, `taxOnShares` $21,814.32.
- Sam's 2027 (as filed in the run): Alex's 2027 return before gifts, as `gifts-carried-back-last-death` worked it, the
  same income, age and tables (born the same day): net income $98,873, federal tax $16,464.97 less $3,356.56 of credits
  (the EI credit on $1,161.12, the age amount $1,341.83 at its net income, and so on) = $13,108.41; Ontario $6,837.35
  less $892.31 = $5,945.04, a surtax of 20% × ($5,945.04 − $5,818) = $25.41, and the $750 premium. No gifts in life.
- Sam's 2028, the final return: the same salary and the same tables (2028's are 2027's grown at nil inflation; Sam is
  67, the age amount on the same net income the same): federal $13,108.41, Ontario $5,945.04 before gifts. Its gift is
  the estate's (s. 118.1(4.1)(a), (5), (5.1)), claimed there first: the least claim whose credit takes the federal tax,
  $200 + ($13,108.41 − $28) / 29% = $45,304.85 (`allowableDonations`), federal nil; Ontario $5,945.04 − ($10.10 + 11.16%
  × $45,104.85 = $5,043.80) = $901.24, no surtax, the $750 premium. It leaves $60,000 − $45,304.85 = $14,695.15.
- Sam's 2027, the year before: its $13,108.41 can take $45,304.85, so it takes all $14,695.15 (`giftCarryBacks.p2`):
  federal credit $28 + 29% × $14,495.15 = $4,231.59; Ontario $10.10 + 11.16% × $14,495.15 = $1,627.76, which takes
  Ontario's tax to $4,317.28, under the surtax's threshold, so the $25.41 goes too. Refund $4,231.59 + $1,627.76 +
  $25.41 = $5,884.76. Nothing is left for Sam's estate's T3 (it has no income besides).
- What the after-run decisions change of the tax the run filed: 2026's $14,969.95 (Alex's gifts) and 2027's $5,884.76
  (Sam's); the 2027 and 2028 returns as the run filed them don't move (Alex's 2027 is the shares', and Sam's 2028
  claimed its own first). Both come after the plan, in its last year: 2028's `reassessedTax` -$20,854.71.

Compared with the engine's figures after it ran (2026-12-06): first, Sam's `giftCarryBacks.p2` refund was $8,822.17, not
$5,884.76: $2,937.41 more, which is 40.16% (29% + 11.16%) of $7,314.27, the gifts Alex's final return without the
shares' gain leaves of the $52,619.12 it keeps ($52,619.12 − $45,304.85). Sam's year before had claimed Alex's 2027
gifts: the engine pooled a donor's gifts in any year without a separation in it, so a former partner's return could
claim them, and Alex's final return with its gain claimed them too. s. 118.1(1) counts the gifts the individual made
(the household's pool is a couple's); fixed in the engine, its own commit (`HouseholdTax.isOwnGift`). With the gift's
donor named and the fix, every figure above as worked: `giftCarryBacks.p2` gifts $14,695.15, refund $5,884.76; Sam's
2028 `allowableDonations` $45,304.85, Ontario $901.24; Alex's every figure as the base's; 2028's `taxOwing` and
`reassessedTax` -$20,854.71. Read from the response: Alex's probate $4,500 (including `sharesFinalReturnTax` and
post-run carry-backs in `owed`, reducing the probated refund), `afterTaxEstate` $403,828.69.
