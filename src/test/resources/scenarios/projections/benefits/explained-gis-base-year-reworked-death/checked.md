Checked by hand when added (2026-11-11), worked from the law before the engine ran: a recovery outstanding at a death
the household outlives. Read: OAS Act s. 18, 37(1), (2), (2.1).

gis-base-year-reworked-couple (its checked.md has the rework and the GIS), with Alex dying December 31, 2027
(lifeExpectancy 71); Sam lives to the end of 2028.

- The rework known at 2027's end finds $552.84 overpaid to each (Alex's s. 18(a), Sam's s. 37(1)), as there.
- Alex's: no later payment of Alex's is left to withhold it from; it is a debt due (s. 37(2)), the estate's, nothing
  being owed to the estate to set it off against (s. 37(2.1)). Paid out of the household's cash-flow account with
  January 2028's payment (a convention: once the death is known, as the Minister recovers it).
- Sam's: withheld from Sam's January 2028 payment, the supplement first (s. 18(a) names "supplement or pension"; the
  order docs/model/gis.md's Conventions gives). Sam is a survivor from January 2028 with no income of Sam's own in the
  base year, so January's GIS is $965.37 and its top-up $176.94 (the trace's deposits): the GIS alone covers the
  $552.84, and nothing of the $764.79 pension is withheld. (Corrected 2026-11-11, after the engine ran: this said the
  GIS first, then the pension, "$764.79 alone covers it", the pension's figure and not the GIS's, which is what pays
  it.)
- So 2028's chequing withdrawals are $552.84 + $552.84 = $1,105.68, two set-offs on January 28, 2028: Alex's, the
  estate's debt, and Sam's.

The engine agreed: 2028's chequing withdrawals $1,105.68; the trace (posted with explain=true, the scenario renamed from
gis-base-year-reworked-death on 2026-11-11 so it pins each) has a BenefitSetOff of $552.84 for each of p1 and p2 on
2028-01-28, and Sam's GIS, top-up and pension deposited gross that day. The response doesn't say which benefit a set-off
came out of (the deposits are gross), so the supplement's being enough is checked here, not in the response.

Sam's 2028 GIS and GAINS (a survivor from 2028), the sales tax credits, the rest of the chequing and the estates are
regression values, not checked here.

Updated for 2027 reference data (2026-12-21): `years[year=2028].trace.household[_type=BenefitSetOff,personId=p1].amount`
552.84 -> 553.14; `years[year=2028].trace.household[_type=BenefitSetOff,personId=p1].date` 2028-01-28 -> 2028-01-27;
`years[year=2028].trace.household[_type=BenefitSetOff,personId=p2].amount` 552.84 -> 553.14;
`years[year=2028].trace.household[_type=BenefitSetOff,personId=p2].date` 2028-01-28 -> 2028-01-27.
