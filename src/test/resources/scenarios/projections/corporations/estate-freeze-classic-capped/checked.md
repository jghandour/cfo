# A classic freeze whose preferred shares' dividends are capped

Checked by hand on 2026-10-24. HoldCo, $2,000,000 in cash earning nothing, frozen on 2027-01-01 at $2,000,000 (Alex the
freezor, a minor child the new shares): a CLASSIC freeze with a 2% dividend rate, the preferred shares' entitlement, so
HoldCo's dividends to Alex are at most 2% × $2,000,000 = $40,000 a year. Alex's spending ($60,000 a year from 2027, no
inflation) draws on HoldCo first, then his TFSA ($200,000); he dies at the end of 2029.

- HoldCo pays $40,000 of non-eligible dividends each year, 2027 to 2029: held to the limit though the shortfall is more.
  The rest comes from the TFSA: in 2027, $60,000 − $40,000 = $20,000 (later years add the tax owing, not checked by
  hand).
- The freeze stays at $2,000,000: a classic freeze redeems nothing (`freezes`: value and remaining $2,000,000).
- The corporate attribution rule (s. 74.4(2); the child is a designated person), at the prescribed 3%
  (tax/prescribed-rates.json, Reg. 4301(c)): all of a classic freeze's payments are dividends on the preferred shares,
  grossed up 15% (tax/personal/2026/federal.json, ITA s. 82(1)(b)), $46,000 a year. 2027, from January 2: $2,000,000 ×
  3% × 364/365 = $59,835.62 − $46,000 = $13,835.62 deemed interest; 2028 and 2029, $60,000 − $46,000 = $14,000 each, as
  the response.
- At Alex's death: HoldCo is worth $2,000,000 − 3 × $40,000 = $1,880,000, less than the preferred shares' $2,000,000, so
  all of it is Alex's (the child's common shares get nothing): a gain of $1,879,900 over the $100 cost.

Not checked by hand: Alex's tax and benefits each year, and the final return.

2026-10-30, the amount for an eligible dependant (ITA s. 118(1)(b); Taxation Act, 2007 s. 9(4)): Alex, single, claims it
for the child (12 to 14), the basic personal amount less the child's income (none). 2027 and 2028: federally $16,452,
14% = $2,303.28, more than the federal tax ($2,005.18, $2,038.88): nil. Ontario's $11,029, 5.05% = $556.97 more credits;
the tax reduction is 2 × ($300 + $554) = $1,708 less the tax, so in 2027, where it already applied (tax $1,683.58 after
it, $1,695.79 before), it doubles: $1,113.94 less ($569.64); in 2028, where the tax of $1,710.83 was past it, the tax
falls to $1,153.86 and the reduction then takes $554.14: $599.72, $1,111.11 less. 2029, Alex's final return with the
shares' gain: federally the phase-out's $14,829, 14% = $2,076.06 less, Ontario $556.97 and the 56% surtax on it, $868.87
less. The tax is $3,119.12, $3,149.99 and $2,944.93 less, $9,214.04 in all, which the heirs get ($1,554,290.41). What it
moves in between (the TFSA's withdrawals, no instalments due, the part of the final return put on the shares, $205.06
more) is the funding's, not checked by hand, as before.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Kid pays HoldCo $100 for the freeze's
new shares, from outside the plan (a dependant's own money), on the freeze's day, into its cash and its capital stock
(the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.secondaryWill` $1,880,000 to $1,880,100; `summary.estates[0].nominal.shares` $1,880,000 to
$1,880,100; `summary.estates[0].nominal.sharesEstateTax` $876,619.81 to $876,668.69;
`summary.estates[0].nominal.sharesGain` $1,879,900 to $1,880,000; `summary.estates[0].nominal.taxOnShares` $876,619.81
to $876,668.69; `summary.milestones[1].nominal.afterTaxEstate` $1,159,061.63 to $1,159,112.75;
`summary.milestones[1].nominal.combined` $2,035,681.44 to $2,035,781.44; `summary.milestones[1].nominal.corporations`
$1,880,000 to $1,880,100; 68 more, nominal and real, each following from the subscription.
