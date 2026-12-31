Checked by hand when added (2026-10-20):

> Checked by hand: HoldCo with $200,000 cash frozen at $1,290,250 pays $52,215.91 in 2027 and winds up at death for
> $1,337,309.09: wasting, the preferred shares have $1,238,034.09 left and the child's common keeps $99,275; standard,
> the preferred shares get $1,290,250 and the child's common $47,059.09.

Re-checked 2026-10-23, when draws on another account began passing through the cash-flow account: only the cash-flow
account's deposits and withdrawals moved, each by the same amount in every year (what the funding policy drew from other
accounts for its payments, now deposited into it and withdrawn for them); every other number, and every balance, the
same.

2026-10-30, the pipeline and the dividend refund (ITA s. 129(1)(a): a refund on "taxable dividends paid" in the year, at
most the RDTOH; s. 84(2), (3); read at Justice Laws). Alex's estate takes his shares through a pipeline, whose note pays
no taxable dividend. They're what's left of the wasting freeze's preferred shares, a fixed claim of $1,238,034.08 paid
first, so any refund HoldCo keeps comes off the residual shares, the child's common. The wind-up: HoldCo's portfolio,
$1,210,000 at a cost of $1,000,000, a $210,000 gain, $105,000 taxable: $52,675 of tax, $32,200 of non-eligible RDTOH
(30⅔%, none before) and a $105,000 CDA (none before). Its $147,784.08 of cash and the portfolio, less the tax, are
$1,305,109.08; with the whole refund $1,337,309.08 is paid out. The child's common, $99,275, are paid in the wind-up's
mix: their $100 of paid-up capital, $105,000 × $99,275 / $1,337,309.08 = $7,794.66 of capital dividend, and $91,380.34
non-eligible, whose refund at 38⅓%, $35,029.13, is more than the $32,200 RDTOH. So none is kept. The estate's `shares`
and `secondaryWill` are $1,238,034.08, `afterTaxEstate` $928,657.47 and `toHeirs` $1,027,932.47, as before the
pipeline's refund was counted (an earlier version of this change took $29,809.64 off the estate's shares by value, which
was wrong).

2026-12-02, paid-up capital returned on estate-freeze redemptions (ITA ss. 84(3), 54(j), 86(2.1)(a),
docs/model/corporations.md): HoldCo's $1,290,250 of frozen preferred shares carry the $100 PUC and $100 ACB of Alex's
common shares.
- In 2027, redeeming $52,455.35 of preferred shares returns $100 × 52,455.35 / 1,290,250 = $4.07 of paid-up capital
  tax-free (`paidUpCapitalReturned` 0 to $4.07) and pays a $52,451.28 deemed dividend (down $5.20 from $52,456.48),
  cutting personal tax by $1.13 ($2,867.98 to $2,866.85) and reducing the required cash draw from $52,456.48 to
  $52,455.35.
- Remaining frozen value is $1,237,794.65 ($1.13 higher), with $95.93 of remaining PUC and ACB ($100 − $4.07). At death,
  `shares` is $1,237,794.65 and `sharesGain` increases from $1,237,693.52 to $1,237,698.72 ($1.13 value + $4.07 ACB
  applied on redemption); the loss carry-back becomes optimal over the 50% solution (within ~$1.40 across the two) and
  `toHeirs` moves to $821,949.69.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $100 for the freeze's
new shares, from outside the plan (a dependant's own money), on the freeze's day, into its cash and its capital stock
(the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $515,119.97 to $515,123.53; `summary.estates[0].nominal.taxOnShares`
$515,119.97 to $515,123.53; `summary.milestones[1].nominal.afterTaxEstate` $722,674.68 to $722,671.12;
`summary.milestones[1].nominal.combined` $1,357,544.66 to $1,357,644.66; `summary.milestones[1].nominal.corporations`
$1,357,544.66 to $1,357,644.66; `summary.milestones[1].nominal.familyShares` $99,275.01 to $99,375.01;
`summary.milestones[1].nominal.toHeirs` $821,949.69 to $822,046.13; `summary.milestones[1].nominal.total` $1,357,544.66
to $1,357,644.66; 34 more, nominal and real, each following from the subscription.
