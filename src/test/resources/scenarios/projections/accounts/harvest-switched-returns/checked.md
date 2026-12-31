Checked by hand when added (2026-11-29), worked from the Act before the engine ran: ITA s. 39(1)(b) and s. 40(1)(b)(i)
(a loss is a disposition's: proceeds less the adjusted cost base), s. 54 "superficial loss" ((a) the same or an
identical property acquired from 30 days before to 30 days after the disposition, (b) still owned at the period's end),
s. 40(2)(g)(i), s. 53(1)(f), s. 38 (half taxable), s. 70(5)(a).

Alex, alone, holds XEQT in a broker account, $100,000 at a cost of $110,000, losing 10% a year, and a fund worth
$100,000 that cost $50,000, of which he realizes $20,000 of gain on purpose at the end of 2026 and of 2027. Nothing else
earns or pays; he dies at the end of 2028.

- 2026, December 31: XEQT is worth $90,000 at $110,000. The $20,000 gain on purpose (the fund's cost $50,000 to
  $70,000); harvesting sells all of XEQT, a $20,000 loss, for the similar fund at $90,000 (a different property). No
  XEQT is acquired from December 1, 2026 to January 30, 2027: the loss stands. Line 13200 nil.
- 2027, December 31: the switched fund is worth $81,000 at $90,000; no XEQT of its own is left. The $20,000 gain on
  purpose (the fund's cost to $90,000). Harvesting sells the switched fund's units, a $9,000 loss within the $20,000 of
  room, and buys XEQT with the $81,000. The switched fund isn't acquired from December 1, 2027 to January 30, 2028 (no
  purchase, no distribution reinvested), and XEQT is no property identical to it (s. 54 (a)): the loss stands. XEQT's
  own loss was a year before, outside its 30 days, so buying XEQT now denies nothing. The holding is XEQT alone again,
  $81,000 at $81,000. Schedule 3: the switched fund, proceeds $81,000, cost $90,000, a $9,000 loss; the fund realized in
  place, a $20,000 gain. Line 13200 $20,000 less $9,000, $11,000; line 12700 $5,500, under the basic personal amount: no
  tax.
- 2028: XEQT falls to $72,900 at $81,000; no gain realized before the death, so none to harvest against. At the death
  everything is deemed sold at its value (s. 70(5)(a)): XEQT's $8,100 loss and the fund's $10,000 gain ($100,000 at
  $90,000), $1,900 net, $950 taxable. The engine has $949.99: XEQT worth $72,899.98 at the death, the year's growth
  worked in its periods, each at the cent (docs/model/projection.md, Cent-level booking), two cents under 10% at once;
  the convention's, not this rule's.

The case it pins: a switched part's own loss harvested, back to the security (`Portfolio.harvestSwitched`). Before, only
a holding's original units were, and the 2027 loss stayed unrealized: 2027's line 12700 $10,000.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.accounts.broker.nominal.harvestedLoss` 9000 ->
9000.01; `years[year=2027].household.accounts.broker.nominal.closing` 81000 -> 80999.99;
`years[year=2027].household.accounts.broker.nominal.adjustedCostBase` 81000 -> 80999.99;
`years[year=2027].household.taxes.p1.nominal.income.sharesGainOrLoss` 11000 -> 10999.99;
`years[year=2028].household.taxes.p1.nominal.taxableCapitalGains` 949.99 -> 950.
