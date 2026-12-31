Checked by hand (2026-11-30), worked from the law before the engine's fix ran (s. 70(5)(a), 88(1)(a), (b), (c), (d),
read in src/test/resources/law/): shares-at-death-subsidiary-property-bumped's plan, but OpCo closes on Alex's death,
December 31, 2026 (`"closes": {"_type": "DEATH", "personId": "p1"}`), wound up into HoldCo under s. 88(1) that day.

- The plan's closing sells OpCo's investments: a $60,000 gain, $15,050.00 of Part I, and $94,150.00 paid up to HoldCo
  (shares-at-death-subsidiary-property-bumped's way (A)). That's the plan's year: OpCo's row and HoldCo's show it, and
  HoldCo holds $94,150 at the year end.
- Alex's shares are valued immediately before the death (s. 70(5)(a)), OpCo standing then, as the closing hadn't yet
  sold anything (a closing on the day of a death, docs/model/shares-at-death.md, Conventions): its investments $100,000
  at a $40,000 cost, HoldCo without what the closing paid it. That's shares-at-death-subsidiary-property-bumped's
  corporations at the death: way (B), OpCo's property distributed to HoldCo at its cost amount and bumped $60,000
  ((d)(i), (i.1), (ii), (iii): no dividends on the shares before the winding-up, the closing's own not yet paid), pays
  $100,000.00 against (A)'s $94,150.00. So Alex's shares are worth $100,000.00, their cost: `sharesGain` nil on the
  final return.
- The estate's wind-up the day after is HoldCo's alone (OpCo is dissolved, no one's to wind up): HoldCo's $94,150 of
  cash less the $9,200.00 of Part IV on OpCo's $64,150 of non-eligible dividends (s. 186(1)(b)), its RDTOH, refunded on
  its wind-up's dividends (s. 129(1)): $94,150.00 paid out to the estate, so `shares` $94,150.00, `sharesWay` DOUBLE_TAX
  and `taxOnShares` $7,732.95, the figures shares-at-death-subsidiary-property-bumped records.

Once the engine ran: it agreed with every figure above. Before the fix the value read the year end, OpCo paid out:
$94,150.00 and a $5,850.00 capital loss on the final return (`sharesGain` -5,850), the tax on the shares the same (no
other income for the loss to reach).
