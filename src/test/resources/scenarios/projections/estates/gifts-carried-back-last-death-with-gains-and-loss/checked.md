Checked by hand when added (2026-12-05).

`gifts-carried-back-last-death-with-gains` with Alex's non-registered investments, $50,000 at a $100,000 cost, deemed
sold at the death too (s. 70(5)): a $50,000 capital loss. What this scenario pins is the re-review's MUST-2
(docs/model/personal-tax.md, In the projection, Gifts carried back at a death decided after the run): a loss of the last
year is decided after the run, on the final return as filed with the cottage's $300,000 gain, which absorbs it. Each
year's tax before gifts is the tables' and the personal tax model's, read from the response.

- 2027, the final return: the gains net $300,000 − $50,000 = $250,000, half taxable: $98,873 + $125,000 = $223,873,
  under the top bracket's threshold. No net capital loss is left (s. 111(8)), so none goes back (no `lossCarryBacks`);
  the run, without the gain, had a $25,000 net capital loss to place.
- Its line 34000 limit is all of net income, $223,873: all $90,000 claimed, $28 + 29% × $89,800 = $26,070.00
  (`federalDonationCredit`), within its federal tax before it: no gift is left, none goes back (no `giftCarryBacks`);
  2026 is as filed, $19,836.49.
- Nothing decided after the run changes the tax the run filed: 2027's `taxOwing` is the real estate's alone,
  `realEstateFinalReturnTax` $32,178.91 (the return's $33,500.87 less its $1,321.96 as the run filed it, the loss
  deducted there), `reassessedTax` nil.
