Checked by hand when added (2026-11-12), worked from the law before the engine ran; one reading corrected after it, at
the end.

Alex and Sam are spouses (s. 251(2)(a), (6)(b)). Alex owns all 100 common shares of Alex Consulting, which opens with
$10,000 of cash at no return, and all of Alex Designs. Alex Consulting earns $300,000 of business income a year, Alex
Designs $250,000; no salaries, dividends or investment income. Both die at the end of 2027.

Alex freezes Alex Consulting on 2026-01-01 (s. 86) at its $10,000: Alex's common shares are exchanged for frozen shares,
which carry no vote (`nonVoting`), and Sam subscribes for 100 new common shares, which vote. The frozen shares' terms
make them a specified class (s. 256(1.1)): not convertible or exchangeable (a), non-voting (b), a fixed dividend (c) of
at most 3% of the $10,000 they were issued for, the prescribed rate on the freeze's day, 2026-01-01 (d)(ii), Reg.
4301(c), `tax/prescribed-rates.json`), and redeemable for their $10,000, the consideration's value (e).

- Both years: Sam's new shares hold every vote of Alex Consulting, so Sam controls it; Alex controls Alex Designs. Not
  (a) or (b): s. 256(1.6)(b) deems a specified class's shares, for s. 256(1.2), "not to have been issued and outstanding
  and not to be owned by any shareholder" (their redemption amount a liability), so Alex's frozen shares give no control
  by value (s. 256(1.2)(c)) even while they're all the value (2026, the opening's values: the frozen shares $10,000, the
  new shares nil); and the spouses are no group in respect of Alex Designs, of which Sam owns no share (s. 256(1.2)(a);
  docs/model/association.md, Readings). Not (e): Alex Designs is controlled by Alex, not by a related group. (c) has the
  controllers related, but needs one of them to own 25% of a class "other than a specified class" of each corporation:
  Sam owns nothing of Alex Designs, Alex's only shares of Alex Consulting are the frozen, a specified class. (d) needs
  the same 25% of the other corporation. Not associated: each its own $500,000 limit (s. 125(2)).
- 2026: Alex Consulting $27,000 federal + Ontario 3.2% to June 30 and 2.2% from July 1 by days, $300,000 × 9.84 / 365 =
  $8,087.67: $35,087.67; Alex Designs $22,500 + $250,000 × 9.84 / 365 = $6,739.73: $29,239.73
  (corporations-freeze-moves-control's 2026, unassociated alike).
- 2027: Alex Consulting $27,000 + 2.2% × $300,000 = $33,600; Alex Designs $22,500 + 2.2% × $250,000 = $28,000.

Without the terms (the frozen class not a specified class), Alex's 100% of the frozen class would make the pair
associated both years by (c) (in 2026 by (b) too, the frozen shares all the value): Alex Designs' limit $200,000, its
other $50,000 at the general rates, its tax $36,641.78 in 2026 and $35,650 in 2027 (corporations-freeze-moves-control's
2027 figures).

After the engine ran (2026-11-12): this check as first written had 2026 associated by s. 256(1)(b), Alex controlling
Alex Consulting by the frozen shares' value; it missed s. 256(1.6)(b), which the engine applies (a specified class's
shares aren't issued or owned for s. 256(1.2)). Read again in the stored Act, the engine is right: corrected above.
Every other figure agreed, and the engine run without the terms gave the figures of the paragraph above.
