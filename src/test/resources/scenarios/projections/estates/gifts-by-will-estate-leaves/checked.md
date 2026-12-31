Checked by hand when added (2026-12-06), before the engine ran, from ITA s. 118.1(1) "total charitable gifts" (c)(i)(C),
(c)(ii)(A), "total gifts" (a)(ii), (iii), s. 118.1(2.1), (3), (4.1)(a), (5), (5.1), s. 152(6)(c), the Taxation Act, 2007
s. 9(21) and the Succession Law Reform Act (Ontario) s. 17(3), (4), (5).

`gifts-by-will-carried-back`'s Alex (a $100,000 salary in each of 2026 and 2027, a will giving $100,000 to charities,
dying at the end of 2027) and Sam, Alex's spouse, separated since June 30, 2022, living to the end of 2028, the plan's
last year. Alex's will's gifts to Sam are revoked (s. 17(3): three years apart before the death, s. 17(4)), so no one in
the plan takes Alex's estate: it leaves the household at the death (LifeEvents.estateLeavesHousehold). What this
scenario pins is a gift by will at a first death whose estate leaves the household: the estate pays it from what it
holds (docs/model/estates.md), so it comes off the estate's own `afterTaxEstate`, never the household's cash-flow
account, and the returns claim it as at any death. Separated, Alex claims no spouse amount and nothing moves between
them, so Alex's returns are `gifts-by-will-carried-back`'s (no corporations: the death isn't decided after the run).

- 2027, Alex's final return claims $45,304.85; 2026 claims $45,323.23, a refund of $18,185.38 (`giftCarryBacks.p1`); the
  estate's T3 has no income and claims nothing of the $9,371.92 left (lost). Alex's 2027 tax $1,651.24.
- Alex's estate's row: `charitableGiftsByWill` $100,000; `afterTaxEstate` is Alex's own property at the death (the
  chequing account, after the year's flows) less the probate and the gift, with the returns' refunds, the $100,000 off
  it once: no household account pays it, so Sam's chequing doesn't move for it.

Checked against the engine's response after it ran (2026-12-06): every figure above as worked; read from it, Alex's
property at the death (`primaryWill`) $349,170.77, the probate $5,040 and the `refund` $36,550.29 (the final return's
own $18,364.91 and the carry-back's $18,185.38): `afterTaxEstate` $349,170.77 − $5,040 − $100,000 + $36,550.29 =
$280,681.06, and Sam's net worth at the end of 2027 is the $50,000 Sam started with.
