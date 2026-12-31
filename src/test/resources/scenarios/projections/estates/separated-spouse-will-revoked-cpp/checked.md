Checked by hand when added (2026-11-11), worked from the law before the engine ran.

separated-spouse-will-revoked's plan (the couple married, separated on 2022-06-30, never divorced; Alex's land and
rental) with cpp-survivor-before-pension's people: Alex (born 1972-01-15) earned above the YMPE from 1990 to 2018 and
dies on December 31, 2026 at 54, before his CPP starts; Sam (born 1972-06-15), with no CPP of her own, dies on December
31, 2027. No inflation or growth but the land's 10%.

- The succession law (separated-spouse-will-revoked's check): three years apart by 2025-06-30, so Alex's will's gift to
  Sam is revoked (Succession Law Reform Act s. 17(3), (2), (4)(a)(i)); no one in the plan takes the land and the rental,
  which leave the household with Alex's estate at the end of 2026.
- Alex's final return (2026) is the same: no CPP was paid him (his pension starts at 65), realEstateGain $360,000,
  personalTax $55,116.53; probate $15,150. Both the estate's, not the household's (ITA s. 159): Sam pays neither.
- Sam is Alex's survivor for the CPP: "survivor ... means (a) if there is no person described in paragraph (b), a person
  who was married to the contributor at the time of the contributor's death" (CPP Act s. 42(1)); a separation doesn't
  end a marriage, and Alex has no common-law partner. Alex made base contributions in 29 calendar years of a 37-year
  contributory period, past the minimum qualifying period (s. 44(3)), and died after 2018, so a survivor's pension is
  payable to Sam (s. 44(1)(d)(ii)), whatever her age. Its amount is cpp-survivor-before-pension's (the same contributor,
  death and survivor; nothing in it turns on the separation): Sam under 65, the flat rate $238.17
  + 37.5% x $1,362.71 = $749.19 a month (s. 58(1)(a)) from January 2027 (s. 72(1)), $8,990.28 in 2027, paid to Sam's
    chequing.
- The death benefit: $2,500 (s. 57(1)(b)). Not s. 57(1.2)'s $5,000: Alex received no retirement pension (c), but a
  survivor's pension is payable as a result of his death, so (d) fails. Paid to Alex's estate (s. 71(1)) the month after
  the death; no heir in the plan takes it (the estate leaves the household), so the estate keeps it: its income (ITA s.
  56(1)(a.1)), other income on its graduated rate estate's T3 for its first taxation year (2026-12-31 to 2027-12-30, s.
  249(1)(b), (5)), with no personal credits at the lowest brackets' rates (14% federal, 5.05% Ontario; 2027's tables are
  2026's grown with no inflation): $350.00 + $126.25 = $476.25. The estate's row: cppDeathBenefit $2,500, its
  estateReturn's tax $476.25, afterTaxEstate $660,000 + $400,000 - $55,116.53 - $15,150
  + $2,500 - $476.25 = $991,757.22.
- Sam's 2027: $8,990.28 of income (T1 line 11400), under the basic personal amounts federal and Ontario, so no tax and
  no health premium (under $20,000). Her sales tax credits are paid on 2025's and 2026's income, nothing of Alex's
  (they're separated), so as separated-spouse-will-revoked's: the chequing at the end of 2027 is its $411.50 +
  $8,990.28 = $9,401.78, Sam's estate (primaryWill, under the probate's $50,000 exemption, no tax on her final return),
  the end's afterTaxEstate and toHeirs.

Before the fix the engine took Sam, separated, for no survivor (LifeEvents.findSpouse leaves a separated spouse out): no
survivor's pension, and the death benefit at s. 57(1.2)'s $5,000.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p2.nominal.cpp.survivor`
8990.28 -> 9232.92.
