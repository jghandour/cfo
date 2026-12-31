Checked by hand (2026-11-01), the loss carry-back for shares whose value is a subsidiary's capital dividend account (ITA
s. 83(2), s. 112(3.2)(a) and s. 164(6), read in src/test/resources/law/; the ways as
shares-at-death-fifty-percent-refund works them).

Alex, 50, single, no other income, holds all of HoldCo (his shares' cost nil), which holds all of OpCo: $100,000 of cash
and a $100,000 CDA, no RDTOH or GRIP. Alex dies at the end of 2026.

- The wind-up: OpCo pays HoldCo its $100,000 as a capital dividend, adding to HoldCo's CDA, and HoldCo pays it out the
  same way. Alex's shares are worth $100,000, all gain: `shares` and `secondaryWill` $100,000.
- The loss carry-back: the estate's loss is $100,000 less the capital dividends past half the lesser of the loss and the
  gain (s. 112(3.2)(a)), $100,000 − $50,000 = $50,000; $50,000 carried back (s. 164(6)), so $50,000 of gain stays,
  $25,000 taxable. Federal 14% × ($25,000 − $16,452) = $1,196.72; Ontario 5.05% × ($25,000 − $12,989) = $606.56; the
  health premium 6% × $5,000 = $300: $2,103.28.
- The pipeline taxes the whole $50,000 taxable gain on the final return ($7,165.78: federal $4,696.72, Ontario
  $1,869.06, the health premium $600); the 50% solution leaves no gain but $50,000 of non-eligible dividends to the
  estate, more than $2,103.28 of tax (federal 14% × $57,500 less 9.0301% × $57,500, $2,857.69, alone). The loss
  carry-back is the least: `sharesWay` LOSS_CARRY_BACK, `taxOnShares` $2,103.28.
