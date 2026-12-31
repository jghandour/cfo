Checked (2026-10-29) against estate-freeze, by comparison: the same plan with its freeze naming no one for the new
common shares. The plan has one dependant, the child, so each dependant subscribes for 100 shares for $100 by default
(PlanNormalizer, Optimize's nominal subscription), exactly what estate-freeze names, and the response is estate-freeze's
(its tables the same set) with one warning more, FREEZE_SHARES_ADDED in 2026. The same plan with no dependant is
invalid-corporations: corporations[0].freeze.shareholders must not be empty.

2026-10-30, the pipeline and the dividend refund (ITA s. 129(1)(a): a refund on "taxable dividends paid" in the year, at
most the RDTOH; s. 84(2), (3); read at Justice Laws). Alex's estate takes his shares through a pipeline, whose note pays
no taxable dividend. They're the frozen preferred shares, a fixed claim of $1,090,250 paid first, so any refund HoldCo
keeps comes off the residual shares, the child's common. The wind-up: HoldCo's portfolio, $1,210,000 at a cost of
$1,000,000 (10% a year on $1,000,000, nothing realized), a $210,000 gain, $105,000 taxable: $52,675 of tax (50 1/6%),
$32,200 of non-eligible RDTOH (30⅔%, none before) and a $105,000 CDA (none before). It holds $1,157,325 before any
refund. The child's common, $99,275 with the whole refund, are paid in the wind-up's mix: their $100 of paid-up capital,
$105,000 × $99,275 / $1,189,525 = $8,763.06 of capital dividend, and $90,411.94 non-eligible, whose refund at 38⅓%,
$34,657.91, is more than the $32,200 RDTOH. So all of it comes back and none is kept. The estate's `shares` and
`secondaryWill` are $1,090,250, `afterTaxEstate` $843,740.04 and `toHeirs` $943,015.04, as before the pipeline's refund
was counted (an earlier version of this change took $29,512.66 off the estate's shares by value, which was wrong).

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $100 for the freeze's
new shares, from outside the plan (a dependant's own money), on the freeze's day, into its cash and its capital stock
(the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $443,455.59 to $443,459.53; `summary.estates[0].nominal.taxOnShares`
$443,455.59 to $443,459.53; `summary.milestones[1].nominal.afterTaxEstate` $647,205.91 to $647,201.97;
`summary.milestones[1].nominal.combined` $1,210,411.50 to $1,210,511.50; `summary.milestones[1].nominal.corporations`
$1,210,000 to $1,210,100; `summary.milestones[1].nominal.familyShares` $99,275 to $99,375;
`summary.milestones[1].nominal.toHeirs` $746,480.91 to $746,576.97; `summary.milestones[1].nominal.total` $1,210,411.50
to $1,210,511.50; 34 more, nominal and real, each following from the subscription.
