Checked by hand when added (2026-12-05).

`gifts-carried-back-last-death`'s Alex (a $100,000 salary to mid-2027, $90,000 given on March 1, 2027, dying at the end
of 2027) with HoldCo, Alex's alone ($300,000 of cash, a $200,000 capital dividend account, no cost base), and Sam,
Alex's former partner (their union ended March 1, 2026), living to 2029: Alex's death is not the plan's last, and no one
in the plan inherits the shares, so they're taxed at it (s. 70(5); PlanEstates). What this scenario pins is the
re-review's MUST-1 (docs/model/personal-tax.md, In the projection, Gifts carried back at a death decided after the run):
the year's gifts go back only past what the final return as filed with the shares' gain claims, decided after the run.
Each year's tax before gifts is the tables' and the personal tax model's, read from the response.

- The shares at death (`sharesWay` LOSS_CARRY_BACK): the estate's loss carried back (s. 164(6)) leaves $50,000 of the
  $300,000 gain on the final return, the part the capital dividend's stop-loss keeps (s. 112(3.2), the estate a trust):
  taxable income $98,873 + $25,000 = $123,873, under the top bracket's threshold (no gift at 33%).
- 2027, the final return as filed with it: federal tax before the gifts $18,796.81 (`federalDonationCredit`, net federal
  tax nil). The least claim whose credit takes it: $200 + ($18,796.81 − $28) / 29% = $64,920.02 (29% × $64,720.02 =
  $18,768.81 at the cent), line 34000. It leaves $90,000 − $64,920.02 = $25,079.98 (the run, filing without the gain,
  would have claimed $45,304.85 and sent $44,695.15 back).
- 2026, the year before: its federal tax ($10,810.46) takes all $25,079.98: $28 + 29% × $24,879.98 = $7,243.19 of
  credit; Ontario's follows the claim, $10.10 + 11.16% × $24,879.98 = $2,786.71. The refund is $10,029.90
  (`giftCarryBacks.p1`: gifts $25,079.98, refund $10,029.90).
- What it changes of the tax the run filed (without the gain): 2026's $10,029.90, and 2027's: its return without the
  gain, its claim held at $64,920.02, has no Ontario tax left ($10.10 + 11.16% × $64,720.02 = $7,232.85 of credit
  against $901.24), $1,651.24 to $750, $901.24 less. Alex's estate stays in the household, so the $10,931.14 is the
  household's after the plan: 2029's `taxOwing` and `reassessedTax`, -$10,931.14.
- 2027's `sharesFinalReturnTax`, $1,323.06, is the gain's: the final return's $2,073.06 less its $750 without it.

Worked again (2026-12-06) for the gifts of a death decided after the run going back to the year before before the shares
at death are worked, on the final return without the shares' gain (docs/model/estates.md, Conventions), each way of the
shares then claiming its own of what's left, the claim no longer held:

- The final return without the gain claims $45,304.85 and leaves $44,695.15; 2026 claims as much as its federal tax can
  use, $200 + ($10,810.46 − $28) / 29% = $37,380.88 (29% × $37,180.88 = $10,782.46 at the cent, $10,810.46 of credit),
  Ontario's $10.10 + 11.16% × $37,180.88 = $4,159.49: the refund is $14,969.95 (`giftCarryBacks.p1`: gifts $37,380.88,
  refund $14,969.95). The final return keeps $90,000 − $37,380.88 = $52,619.12.
- The final return with the gain (the way still LOSS_CARRY_BACK, its T3 as before): it would need $64,920.02 and has
  $52,619.12: $28 + 29% × $52,419.12 = $15,229.54 of its $18,796.81 federal tax, $3,567.27 left; Ontario $8,555.91 less
  $10.10 + 11.16% × $52,419.12 = $5,860.07, $2,695.84; with the $750 premium, $7,013.11. Without the gain it claims
  $45,304.85 of the $52,619.12, as the run filed it: $1,651.24. `sharesFinalReturnTax` $5,361.87, `taxOnShares`
  $21,814.32 ($4,038.81 more).
- What it changes of the tax the run filed: 2026's $14,969.95 alone (the final return without the gain is as filed), so
  2029's `taxOwing` and `reassessedTax` are -$14,969.95. The $4,038.81 moves from the household to the shares: the
  estate (`familyShares`) $278,185.68, the household $293,383.67 at the end, their sum as before; the year before's
  credit, at the same rates as the final return's, takes $12,300.90 more of the gifts.
