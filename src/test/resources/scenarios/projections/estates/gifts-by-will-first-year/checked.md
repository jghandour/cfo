Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(C),
(c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(3), (4.1)(a), (5), (5.1) and the Taxation Act, 2007 s. 9(21).

`gifts-by-will-carried-back`'s Alex (a $100,000 salary, a will giving $100,000 to charities, dying at the end of 2027)
with the plan starting on January 1, 2027: the death is in the plan's first year. What this scenario pins is a gift by
will at a death with no year before filed in the plan: nothing goes back (docs/model/projection.md, Gifts carried back
at a death: the plan has no return for the year before, docs/model/README.md, Scope), the final return claims what its
federal tax can use and the estate's T3 the rest, within its limit. The 2027 tables are 2026's at the plan's 0%
inflation, so the final return's tax before the gifts is `gifts-by-will-carried-back`'s 2027, checked there (the same
income).

- 2027, the final return: federal tax before the gifts $13,108.41; the least claim whose credit takes it all is $200 +
  ($13,108.41 − $28) / 29% = $45,304.85 (line 34000, within all of net income, (a)(ii)). Ontario's credit at that claim
  is $10.10 + 11.16% × $45,104.85 = $5,043.80 against $5,945.04, leaving $901.24 of basic Ontario tax.
- No `giftCarryBacks`: no return of 2026 in the plan.
- The estate's T3: `donations` $100,000, $45,304.85 deducted by the deceased so far; it has no income (no CPP death
  benefit), so its limit, 75% of nil ((a)(iii)), claims nothing and leaves all $54,695.15 lost.
- With the T3's $54,695.15 left lost, the final return raises its claim past the federal tax (Taxation Act, 2007 ss.
  9(21), 20): Ontario's $300 basic tax reduction (`2 × $300 − basic tax`) zeroes Ontario tax once basic tax falls to
  $300.00, needing $5,945.04 − $300.00 = $5,645.04 of Ontario donation credit. The least cent giving $5,645.04 is
  $50,692.25 ($10.10 + 11.16% × $50,492.25 = $5,645.0351 → $5,645.04; +$5,387.40 over the federal-tax claim). Ontario
  tax is nil and only the $750 health premium remains ($901.24 saved, `reassessedTax` and `taxOwing` -$901.24); the
  estate's T3 carries forward $100,000 − $50,692.25 = $49,307.75.
- The estate pays the $100,000 from what it holds: `afterTaxEstate` (and `toHeirs`) is the household's end of the plan
  less the probate and the gift, the estate's row showing `charitableGiftsByWill` $100,000.

Checked against the engine's response after it ran (2026-12-09): every figure above as worked; the household's end of
the plan, $293,442.43 ($292,541.19 + $901.24), and the probate, $3,660 (+$15 on the larger refund, $19,266.15), read
from it: `afterTaxEstate` $189,782.43.
