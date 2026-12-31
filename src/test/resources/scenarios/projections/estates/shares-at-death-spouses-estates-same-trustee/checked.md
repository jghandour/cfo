Checked by hand (2026-11-29), worked from the law before the engine ran: spouses' estates under the same estate trustee,
each holding a corporation, wound up after the year of death, are associated through the trustee (ITA s. 104(1), s.
256(1)(b)) and s. 256(4) doesn't save them, so the wind-ups share one business limit (s. 125(3)). The corporate rates
and figures as shares-at-death-wound-up-later-associated works them (the same corporations and incomes, held there by
one person).

Alex and Sam, married, both 60 and retired, die on December 31, 2026 (the plan fixes the day, not the hour: neither is
taken to survive the other, Ontario's Succession Law Reform Act s. 55(1), so neither estate takes from the other). Alex
holds all of OpCo ($400,000 of active business income a year), Sam all of BCo ($300,000); neither holds the other's (no
cash, no returns; the shares' cost and paid-up capital $0). Each will names Pat, outside the plan and related to
neither, the estate trustee; no gift over. The estates wind both up 182 days after the deaths, on July 1, 2027.

- Control: from the deaths each estate holds its deceased's shares (s. 70(5)(b), s. 104(1)), a trust read to include its
  trustee having control of its property (s. 104(1)): Pat controls OpCo and BCo, the same person controlling both, so
  they're associated (s. 256(1)(b)). s. 256(4) (with the Interpretation Act's s. 33(2)) saves corporations associated
  only through the same trustee where the trustee acquired control under estates created by individuals dealing with
  each other at arm's length: Alex and Sam are married, related (s. 251(2)(a), (6)(b)) and so not at arm's length (s.
  251(1)(a)): no saving. Before the deaths neither controls the other's corporation or holds 25% of a class of it (s.
  256(1)(b) to (e)): unassociated.
- 2026: the deaths' period (from December 31, the rest of the day a time in the year, docs/model/association.md) has Pat
  controlling both, so they're associated in 2026 (s. 256(1): "at any time in the year"): the group's $500,000 shared
  largest first, OpCo $400,000, BCo $100,000, the taxes $46,783.56 and $64,695.89 (BCo's GRIP $144,000), the values at
  death, wound up from December 31, $353,216.44 and $235,304.11, as the template works them.
- 2027 to July 1: associated all year through Pat (s. 256(1)(b)): the agreement OpCo $351,232.88, BCo $148,767.12, each
  by its 182 days (s. 125(5)(b)); the wind-ups' taxes $25,768.68 and $28,073.78; the payouts OpCo $525,803.92, BCo
  $355,997.45, as the template works them.
- Without Pat named (each estate its own controller, related to no one) neither year would be associated: OpCo's 2026
  tax $46,783.56 on its own limit, BCo's $35,087.67 (federal 9% × $300,000 = $27,000.00, Ontario $34,500 − $26,412.33 =
  $8,087.67); in 2027 each its own $500,000 × 182/365 = $249,315.07, more than its income: OpCo $198,356.16 × (9% +
  2.2%) = $22,215.89, BCo $148,767.12 × 11.2% = $16,661.92 (shares-at-death-unrelated-estates-same-trustee).

Worked after the engine ran: each estate's way out of its shares and the tax on it, and the after-tax estates (the
shares at death and estate income tax calculators', each checked by its own model).

The engine's (2026-11-29), reconciled line by line against its shares at death request and response
(SharesAtDeathRequestsChecks' request): associated in 2026 (Schedule 23 OpCo 80%, BCo 20%) and in the wind-ups' year
(one group, `opco+bco`). Two conventions, each the engine's documented one, take the hand's cent figures to its own:
- Schedule 23's column 5 at two decimals (docs/model/corporate-tax.md, Conventions: largest business income first, a
  member the limit doesn't run out on rounded up, the largest taking the rest): BCo 148,767.12 / 500,000 = 29.7534%, so
  29.76%, OpCo 70.24%; the limits $351,200 and $148,800, by 182 days $175,119 and $74,196 (s. 125(5)(b), whole dollars).
- The T2's lines in whole dollars (docs/model/corporate-tax.md, Rounding). OpCo: taxable income $198,356; federal basic
  tax 38% $75,375, abatement 10% $19,836, small business deduction 19% × $175,119 = $33,273, general reduction 13% ×
  $23,237 = $3,021: $19,245; Ontario 11.5% $22,811 less 9.3% × $175,119 = $16,286: $6,525; $25,770. BCo: $148,767;
  federal basic tax $56,531, abatement $14,877, small business deduction 19% × $74,196 = $14,097, general reduction 13%
  × $74,571 = $9,694: $17,863; Ontario $17,108 less 9.3% × $74,196 = $6,900: $10,208; $28,071. 2026's net tax likewise
  $46,783 and $64,696.
- The payouts: OpCo $400,000 − $46,783 + $198,356.16 − $25,770 = $525,803.16, BCo $300,000 − $64,696 + $148,767.12 −
  $28,071 = $356,000.12: the engine's to the cent. Unassociated, BCo's would be about $397,000.

Its corporations' filings are shares-at-death-wound-up-later-associated's line for line (one holder there, two estates
here; the request's corporations and the calculator's figures compared field by field): the shares $881,803.28 in all in
both, as that scenario's response records (its checked.md's last figure, $881,804.28, predated A17's two-decimal
Schedule 23, the move now noted there).
