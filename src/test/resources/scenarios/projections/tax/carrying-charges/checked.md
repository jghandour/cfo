Checked by hand when added (2026-10-25).

Alex and Sam hold a non-registered account jointly (half each): $1,000,000 at its cost, all its 5% return interest. In
2026 they pay $2,000 of interest on money borrowed for it, an expense marked carryingChargeFor the account, so each
deducts half on line 22100. Compared with the same plan without the mark (only these lines differ):

- Each: carrying charges $1,000; net and taxable income $25,308.58 (half the account's $50,617.16 of interest) less
  $1,000 = $24,308.58.
- Federal (`tax/personal/2026/federal.json`): 14% × $1,000 = $140 less ($1,239.92 to $1,099.92).
- Ontario (`tax/personal/2026/on.json`), $120.35 less: 5.05% × $1,000 = $50.50 of tax; the health premium, 6% of income
  over $20,000 up to $300, from $300 to $258.51 ($41.49); and the Ontario tax reduction (Taxation Act, 2007 s. 20(4))
  now applies, 2 × $300 less the tax of $571.64 = $28.36. Total tax $2,162.06 to $1,901.71 each.
- The expense is the year's spending: $2,000 under its id, interest.

2026-10-25: a holding's yields are their share of what it grows over each period (the rate × ((1+r)^t − 1) / r, not × t:
simple interest over a year of periods paid more than the holding earned, s. 12(3)), so no excess goes into the cost
base to come back as a capital loss. The $1,000,000 at 5%, all of it interest, pays $50,000 (was $50,617.16), the cost
base $1,050,000 and no loss; net income $24,000 after the carrying charges, the tax and credits from it.
