# Ontario's tax reduction for a child who turns 18 in the year a parent dies

Checked by hand 2026-11-13, worked before the engine ran: the 2026 Ontario returns. The rest of the projection (2027,
the cash, the estates, the benefits) is the engine's, a regression.

Alex and Sam (both born 1970-01-01, a couple) have Kid, born 2008-03-15. Alex dies December 31, 2026; Sam lives
through 2027. Their only 2026 income is RRSP withdrawals, each RRSP emptied: Alex $30,000, Sam $40,000. No inflation.

Who counts Kid (Taxation Act, 2007, stored):
- s. 20(6)(b) lets one include a child in the reduction's B only if "the individual or the individual's cohabiting
  spouse or common-law partner, if any, with whom the individual resided on December 31 in the year was the eligible
  individual in respect of the dependant, (i) immediately before the dependant ceased to be a qualified dependant of the
  eligible individual, and the dependant did not become the qualified dependant of any other eligible individual during
  the year, or (ii) at the end of the year, in any other case". Kid turns 18 on March 15, 2026 and stops being a
  qualified dependant then (ITA s. 122.6 "qualified dependant" (a)), becoming no one else's: (i). The eligible
  individual just before is the parent the child benefits pay that month, the first parent alive
  (docs/model/child-benefits.md, Conventions): Alex.
- s. 20(2): one who "resides with a cohabiting spouse or common-law partner on December 31" and has the greater income
  includes a qualified dependant of whom either was the eligible individual. Alex and Sam live together on December 31
  until Alex's death that day (docs/model/personal-tax.md, Readings), so Sam, with $40,000 against $30,000, counts Kid.
  s. 20(6)(b) holds through Sam's cohabiting spouse Alex, with whom Sam resided on December 31.

Ontario, 2026 (tax/personal/2026/on.json: 5.05%, the basic personal amount $12,989; the reduction's $300 and $554):
- Sam claims the amount for an eligible dependant for Kid, unmarried for the rest of December 31 (ITA s. 118(1)(b); Kid
  under 18 at a time in the year), Ontario's $11,029 (s. 9(4)): $2,020 − 5.05% × ($12,989 + $11,029) = $807.09; the
  reduction 2 × ($300 + $554) = $1,708 is more than that, so Ontario tax nil; the health premium $450.
- Alex: $1,515 − 5.05% × $12,989 = $859.0555; no child in B, and 2 × $300 is less than the tax, so no reduction:
  $859.06; the health premium $300.

History: first recorded 2026-11-13 with Kid on Alex's return (Alex $10.11, Sam $807.09), the engine then ending the
cohabitation at a December 31 death. s. 20(2) read for a death on December 31 moved Kid to Sam: $41.86 more for the
household.
