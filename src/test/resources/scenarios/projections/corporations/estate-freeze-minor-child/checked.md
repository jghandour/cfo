Checked by hand (2026-11-01), against estate-freeze by comparison: the same freeze with the child, the new common
shares' holder, born in 2015 (11 at the freeze) instead of 2000. ITA s. 74.4(2), (3)(a) and s. 74.5(5)(b), read in
src/test/resources/law/.

- The freeze on January 1, 2027 is Alex's transfer of his common shares to HoldCo for its preferred shares, all excluded
  consideration, so the outstanding amount is the shares' value then, HoldCo's $1,090,250 (estate-freeze's check). The
  child is under 18 and holds all the new common shares, and HoldCo, holding only investments, isn't a small business
  corporation, so Alex is deemed to receive interest for the period after the transfer, January 2 to December 31, 364
  days: $1,090,250 × 3% × 364/365 = $32,617.89 (`tax/prescribed-rates.json`). No dividends, so nothing comes off. An
  adult child (estate-freeze) isn't a designated person: none there.
- Alex's 2027 return is estate-freeze's plus $32,617.89 ($577,692.89), with the child an eligible dependant (Alex is
  single): federal 33% × $32,617.89 = $10,763.90 less 14% × the amount at this income (the basic personal amount's
  minimum, $14,829, `tax/personal/2026/federal.json`) $2,076.06: $8,687.84 more. Ontario 13.16% × $32,617.89 = $4,292.51
  less 5.05% × $11,029 = $556.96, $3,735.55, with the surtax's 56% on it: $5,827.44 more (the surtax on the totals, a
  cent from the parts). $14,515.28 more, $261,625.74, $300 of it settled from chequing in the year.

Not checked by hand: the child benefits ($4,321.50 in 2027) and the sales tax credits for a parent, whose calculators'
models check them, and what they move in the estate.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $100 for the freeze's
new shares, from outside the plan (a dependant's own money), on the freeze's day, into its cash and its capital stock
(the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $443,455.59 to $443,459.53; `summary.estates[0].nominal.taxOnShares`
$443,455.59 to $443,459.53; `summary.milestones[1].nominal.afterTaxEstate` $651,755.91 to $651,751.97;
`summary.milestones[1].nominal.combined` $1,214,961.50 to $1,215,061.50; `summary.milestones[1].nominal.corporations`
$1,210,000 to $1,210,100; `summary.milestones[1].nominal.familyShares` $99,275 to $99,375;
`summary.milestones[1].nominal.toHeirs` $751,030.91 to $751,126.97; `summary.milestones[1].nominal.total` $1,214,961.50
to $1,215,061.50; 34 more, nominal and real, each following from the subscription.

Updated for 2027 reference data (2026-12-21): `years[year=2027].nominal.childBenefits` 4321.5 -> 4429.5.
