Checked by hand when added (2026-11-12), before the engine ran, against ITA s. 157(1.2), (1.3), (1.4), s. 181.2(3), s.
186(1)(b) and s. 125(1) (src/test/resources/law).

corporation-loss-carry-back-holder-part-iv with two openings and HoldCo in business: OpCo opens with $1,000,000 of
taxable capital (its net assets) and HoldCo with $9,100,000, and HoldCo earns $10,000 of active business income a year
(Alex active in it). OpCo's own figures are that scenario's (its return depends on none of this): net assets
$1,024,916.67, $979,558.89 and $792,001.18 at the ends of 2026 to 2028, the last with its 2028 loss carried back and its
refund of $19,272.03 owed to it; its 2027 dividend refund, gone with the carry-back, took HoldCo's 2027 Part IV of
$30,308.15 with it (s. 186(1)(b)), owed back to HoldCo at 2028's end (`payersCarryBackTax` −$30,308.15).

HoldCo's own tax on its $10,000, all within the group's business limit (ground by the group's capital, about $10.1
million, to about $498,000): federal 38% − 10% − 19% = 9%, $900; Ontario 11.5% less 8.3% to June 30 and 9.3% from July
1, 2026, $269.59 in 2026 and $220 a year after: $1,169.59, $1,120, $1,120. It deducts under s. 125 each year (s.
157(1.2)(c)), and the group's taxable income is within $500,000 each year ((1.2)(a), (1.3)(b)).

Taxable capital (s. 181.2, the opening's moved by the change in net assets):
- OpCo: $1,024,916.67, $979,558.89, $792,001.18.
- HoldCo: 2026 $9,100,000 + $10,000 − $1,169.59 = $9,108,830.41; 2027 + $10,000 + $100,000 − $1,120 − $30,308.15 =
  $9,187,402.26; 2028 + $10,000 − $1,120 + $30,308.15 = $9,226,590.41.
- The group's ((1.4)(b)): 2026 $10,133,747.08, 2027 $10,166,961.15, 2028 $10,018,591.59. Each over $10 million, as the
  openings' $10,100,000 is for 2025: HoldCo is never a small-CCPC, and pays monthly every year (`qualifiesForQuarterly`
  false).
- Without the Part IV owed back to HoldCo in its 2028 sheet (the carry-back dry run's holder side), 2028's group capital
  would be $10,018,591.59 − $30,308.15 = $9,988,283.44, within $10 million, and HoldCo would be taken as quarterly in
  2028; without OpCo's refund in its sheet too, $9,969,011.41.

Alex's estate isn't worked here.

The engine gives these figures to the cent. With the dry run's holder side taken out (the payer's Part IV change to its
holders left at nil, OpCo's refund kept), it gave HoldCo's 2028 `qualifiesForQuarterly` true (run after, 2026-11-12).
