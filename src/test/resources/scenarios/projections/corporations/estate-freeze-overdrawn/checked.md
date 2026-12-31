Checked by hand when added (2026-10-20):

> Checked by hand: HoldCo with $200,000 cash frozen at $1,290,250 pays $52,215.91 in 2027 and winds up at death for
> $1,337,309.09: wasting, the preferred shares have $1,238,034.09 left and the child's common keeps $99,275; standard,
> the preferred shares get $1,290,250 and the child's common $47,059.09.

Re-checked 2026-10-23, when draws on another account began passing through the cash-flow account: only the cash-flow
account's deposits and withdrawals moved, each by the same amount in every year (what the funding policy drew from other
accounts for its payments, now deposited into it and withdrawn for them); every other number, and every balance, the
same.

2026-12-02, paid-up capital returned on estate-freeze redemptions (ITA ss. 84(3), 54(j), 86(2.1)(a),
docs/model/corporations.md): All $10,000 of frozen preferred shares (with $100 PUC and $100 ACB from the common shares)
are redeemed in full in 2027:
- Under s. 84(3), HoldCo returns $100 of paid-up capital tax-free (`paidUpCapitalReturned` 0 to $100), so of the
  $52,429.18 cash needed ($27.30 less tax than before), $100 is tax-free PUC and $52,329.18 is dividends ($10,000 -
  $100 = $9,900 deemed dividend + $42,429.18 ordinary dividends), down from $52,456.48. Personal tax falls $27.30 from
  $2,867.98 to $2,840.68.
- Under s. 54(j), proceeds of disposition equal the $100 PUC returned, matching the $100 ACB ($0 gain/loss on
  redemption), reducing closing ACB to $0. At Alex's death at the end of 2027, `sharesGain` moves from -$100 to $0 and
  `sharesFinalReturnTax` from -$14.83 to $0; HoldCo cash/netAssets rise by $27.30 to $147,570.82 / $1,357,570.83 and
  `toHeirs` moves to $1,337,095.83.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $100 for the freeze's
new shares, from outside the plan (a dependant's own money), on the freeze's day, into its cash and its capital stock
(the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.milestones[1].nominal.combined` $1,357,570.83 to $1,357,670.83; `summary.milestones[1].nominal.corporations`
$1,357,570.83 to $1,357,670.83; `summary.milestones[1].nominal.familyShares` $1,337,095.83 to $1,337,195.83;
`summary.milestones[1].nominal.toHeirs` $1,337,095.83 to $1,337,195.83; `summary.milestones[1].nominal.total`
$1,357,570.83 to $1,357,670.83; 27 more, nominal and real, each following from the subscription.
