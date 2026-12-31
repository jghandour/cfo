Checked by hand 2026-11-11, from the Estate Administration Tax Act, 1998 and the guide to the Estate Information Return
(9955E, 2019/12); the figures were set up before the run, this file written after it.

Alex, single, lives in Ontario and dies at the end of 2026 with a home in Ontario ($500,000, the principal residence)
and a condo in Florida ($300,000, its cost, no growth: no gain), both under the will, and an empty chequing account.

- The guide's Section D: "Do not include real estate situated outside Ontario": the condo (`provinceOrState` US-FL) is
  probated where it is, not in the estate Ontario's tax is on.
- Value of the estate: the home, $500,000. Tax (s. 2(6.1)): ($500,000 − $50,000) / $1,000 × $15 = $6,750 (`probate`).
  With the condo in it, $800,000, it would be $11,250.
- The estate's `primaryWill` is still $800,000: both pass under the will; only Ontario's tax leaves the condo out. The
  Florida probate on it isn't modelled (docs/model/probate.md).
