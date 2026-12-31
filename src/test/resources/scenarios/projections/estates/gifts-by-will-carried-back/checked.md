Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(C),
(c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(2.1), (3), (4.1)(a), (5), (5.1), s. 152(6)(c) and the Taxation Act,
2007 s. 9(21).

`gifts-carried-back-last-death`'s Alex (a $100,000 salary in each of 2026 and 2027, dying in 2027, the plan's last year)
gives nothing in life; their will gives $100,000 to charities (`charitableGiftsByWill`, inflation nil, so $100,000 at
the death). What this scenario pins is a gift by will claimed on the final return first, then on the year before, then
on the estate's T3 (the planner's convention, docs/model/estates.md), and paid by the estate. Each year's tax before
gifts is `gifts-carried-back-last-death`'s, checked there (the same income and tables).

- The gift is the graduated rate estate's (s. 118.1(4.1)(a), (5)), made when the estate pays it, on the day it applies
  for the estate certificate (the day after the death), within 60 months and of property it took on the death: s.
  118.1(5.1) applies, so the final return and the year before may claim it ((c)(i)(C)), the individual's alone.
- 2027, the final return: federal tax before the gifts $13,108.41; the least claim whose credit takes it all is $200 +
  ($13,108.41 − $28) / 29% = $45,304.85 (line 34000, within all of net income, (a)(ii)), the estate's gift its only
  gift. It leaves $100,000 − $45,304.85 = $54,695.15.
- 2026, the year before (`giftsCarriedBack` YEAR_OF_DEATH_FIRST): its federal tax, $13,113.74, takes $200 + ($13,113.74
  − $28) / 29% = $45,323.23, under the $54,695.15 left, so it claims that: federal tax nil. Ontario's credit follows the
  federal claim: 5.05% × $200 + 11.16% × $45,123.23 = $10.10 + $5,035.75 = $5,045.85, leaving $5,946.96 − $5,045.85 =
  $901.11, under the surtax's threshold, and the $750 premium: $1,651.11. The refund is $19,836.49 − $1,651.11 =
  $18,185.38 (`giftCarryBacks.p1`: gifts $45,323.23, refund $18,185.38). No minimum tax (taxable income $98,873, under
  the exemption), so the final return filed again is as filed.
- The estate's T3 for its first year: `donations` $100,000, `donationsClaimedByTheDeceased` $45,304.85 + $45,323.23 =
  $90,628.08; it has no income (no CPP death benefit), so its limit, 75% of nil ((a)(iii)), claims nothing and $9,371.92
  is carried forward, which no later T3 of the plan's takes (lost).
- The estate pays the $100,000 from what it holds, after the plan: the end of the plan's `afterTaxEstate` (and
  `toHeirs`) is the household's $385,120.56 less the probate, $5,040, and the gift: $280,080.56. The estate's row shows
  `charitableGiftsByWill` $100,000, and its `refund` is the final return's and the carry-back's $18,185.38.

Checked against the engine's response after it ran (2026-12-06): every figure above as worked.
