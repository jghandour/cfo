Checked by hand (2026-12-01), after the engine ran: shares-at-death-no-spouse with Sam holding all of OpCo ($10,000 of
cash, her shares' cost nil). Alex's estate winds HoldCo up on January 1, 2027 (no heir to his shares); Sam dies at the
end of 2027, and the corporations her shares are valued among are those still standing then (SharesAtLastDeath): OpCo,
not HoldCo, gone as a closed one is (before the fix the run failed, "No entry for holdco").

- 2026: `corporations` $100,000 + $10,000 = $110,000; Alex's figures as in shares-at-death-no-spouse.
- Sam's shares at her death: OpCo's wind-up pays her estate its $10,000, all a deemed dividend (s. 84(2), nil paid-up
  capital), non-eligible; the way taken the double tax (`DOUBLE_TAX`): her final return's $10,000 gain, half taxable, is
  under her credits (`sharesFinalReturnTax` nil); the estate's T3 (a graduated rate estate, no personal amount): the
  dividend grossed up 15% to $11,500, federal 14% × $11,500 = $1,610 less the credit 9/13 of the $1,500 gross-up,
  $1,038.46: $571.54; Ontario 5.05% × $11,500 = $580.75 less 15.2283% of the gross-up, $228.42 (Taxation Act, 2007 s.
  19.1(a.4), years ending after 2026): $352.33; `taxOnShares` $923.87.
- Sam's estate: her primary will $50,411.50 (as in shares-at-death-no-spouse), probate on it $15; her secondary will the
  OpCo shares, $10,000: `afterTaxEstate` $50,411.50 − $15 + $10,000 − $923.87 = $59,472.63; `toHeirs` with Alex's
  estate's $83,547.55, $143,020.18; 2027 `corporations` $10,000.

The engine agreed with every figure above.
