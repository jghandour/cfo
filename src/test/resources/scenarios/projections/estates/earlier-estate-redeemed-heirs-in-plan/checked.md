Checked by hand when added (2026-12-07), worked from the law before the engine ran: earlier-estate-shares-redeemed with
Alex and Sam no longer a couple (common-law partners from 2000 until they separated in 2010, so neither each other's
common-law partner nor related since, s. 248(1) "common-law partner", 251(6)(b); no gift revoked) and no Alex
Consulting, so Sam, in the plan, is the heir to Alex's estate.

Alex owns 30 of Sam Designs' 100 common shares (cost and paid-up capital nil); Sam owns the other 70. Alex dies on
December 31, 2026: with no spouse there's no heir to his shares (s. 70(6) doesn't reach them), so they're deemed sold at
their value (s. 70(5)) and his estate holds them; Sam is its heir in the plan, so the estate's figures stay in the plan
(`netWorth.estates`). On January 1, 2027 Sam Designs redeems the estate's 30 shares (s. 84(3)), running on, Sam its only
holder from that day.

- Sam Designs' 2026, from the law: $250,000 of active business income, associated with no one (no other corporation), so
  all within the $500,000 business limit. Federal 38% − 10% − 19% = 9%, $22,500. Ontario 11.5%, $28,750, less its small
  business deduction at 8.3% for the 181 days to June 30 and 9.3% for the 184 from July 1
  (`tax/corporate/2026/on.json`): $10,289.73 + $11,720.55, $22,011 on the form, so $6,739. Tax $29,239; net assets at
  its close $250,000 − $29,239 = $220,761; no general rate income pool (no income at the general rate), no capital
  dividend account; nothing paid in 2026. (First worked at Ontario's 3.2% for the whole year, $30,500; the engine's run
  showed the table's mid-year rate, and the figures below were worked again from it.)
- The price: 30% of $220,761 = $66,228.30, all a deemed dividend (s. 84(3)(a): no paid-up capital); the shares' value at
  the death too, so Alex's gain on them is $66,228.30.
- Its parts: no CDA and no GRIP, so whether s. 83(2) is elected or not, all $66,228.30 is a non-eligible taxable
  dividend (elected, the excess past the nil account a separate taxable dividend, s. 184(3)(c)).
- The estate's proceeds nil (s. 54 "proceeds of disposition" (j)), its cost $66,228.30 (s. 70(5)(b)): a loss of
  $66,228.30, no capital dividend so no stop-loss reduction (s. 112(3.2)(a)).
- Affiliated immediately after (`affiliatedImmediatelyAfter`): Sam is a majority-interest beneficiary of the estate (its
  only heir, s. 251.1(3)) and controls Sam Designs, holding every voting share left (s. 251.1(1)(b)(i)), so the estate
  is affiliated with it (s. 251.1(1)(g)): its loss is nil (s. 40(3.6)) but for the part the legal representative elects
  to carry back (s. 164(6), s. 40(3.61)), the most s. 164(6)(a) allows worked with the loss before s. 40(3.6) (Reading
  8): $66,228.30.
- `LOSS_CARRY_BACK` carries all $66,228.30 back: nothing denied, the final return's net gain on the shares nil. Under
  `DOUBLE_TAX` the whole loss would be denied: the loss carry-back leaves the estate more.
- Sam Designs' 2027: the price paid from its cash on January 1, a non-eligible dividend of $66,228.30.

The engine agreed on the price, the way and the final return's tax on the shares (nil). Worked after it ran: the
estate's tax on the dividend, $8,178.29 (the estate income tax calculator's), so the estate's $66,228.30 − $8,178.29 =
$58,050.01, in `netWorth.estates` at the end of 2027, Sam its heir. The response doesn't show
`affiliatedImmediatelyAfter`: with the whole loss carried back it moves no figure here (`AffiliationsTest` pins it).
