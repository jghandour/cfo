Checked by hand when added (2026-11-09), worked from the Act before the engine ran: ITA s. 39(1)(b) and s. 40(1)(b)(i)
(a loss is a disposition's: proceeds less the adjusted cost base immediately before), s. 54 "superficial loss" (the same
property acquired again from 30 days before to 30 days after and still owned then), s. 40(2)(g)(i), s. 53(1)(f), s. 38
(half taxable).

Alex holds a broker account of his own: an equity fund worth $20,000 that cost $10,000, earning nothing, and a bond fund
worth $10,000 that cost $10,000, losing 10% a year. No other income.

- 2026, January 1: a $1,350 roof sells 4.5% of each fund: the equity's $900 at $450, a $450 gain; the bonds' $450 at
  $450, nil. Left: equity $19,100 at $9,550; bonds $9,550 at $9,550.
- 2026, December 31: the bonds are worth $8,595 at $9,550, a $955 loss. Harvesting sells as much as offsets the year's
  $450 of gains: $450 of loss, 450/955 of the units ($4,050 at $4,500), switched into a similar fund at $4,050
  (docs/model/projection.md). The bond fund kept: $4,545 at $5,050; the switched fund: $4,050 at $4,050. Line 13200 $450
  less $450, nil.
- 2027, January 1: a $2,769.50 furnace sells a tenth of each property: the equity's $1,910 at $955, a $955 gain; the
  bond fund's $454.50 at $505, a $50.50 loss (no bond fund acquired within 30 days, so not superficial); the switched
  fund's $405 at $405, nil. $904.50 net. Left: equity $17,190 at $8,595; bond fund $4,090.50 at $4,545; switched fund
  $3,645 at $3,645.
- 2027, December 31: the bond fund is worth $3,681.45 at $4,545 ($863.55 loss), the switched fund $3,280.50 at $3,645
  ($364.50 loss). Only the bond fund's units are harvested: selling the switched fund's to go on holding the switched
  fund acquires the same property at once and still owns it, a superficial loss (s. 54(a), (b)), nil (s. 40(2)(g)(i))
  and added back to its cost base (s. 53(1)(f)). All $863.55 is under the $904.50 of room: the bond fund's units all
  sold, $3,681.45 at $4,545, into the switched fund: $6,961.95 at $7,326.45. Line 13200 $904.50 less $863.55: $40.95,
  $20.48 taxable, under the basic personal amount.
- 2028: the switched fund falls to $6,265.755 at $7,326.45; nothing of the security's own units is left to harvest. Alex
  dies at its end: everything deemed sold at its value (s. 70(5)(a)), the equity's $8,595 gain and the switched fund's
  $1,060.695 loss, $7,534.305 on the final return ($7,534.30 shown).

The case it pins: a harvest takes only the original units' loss (`Portfolio.harvestLosses`). Before, it took each part's
loss as its share of the holding's, and the switched part's share lowered its cost base with no disposition booked: in
2027 $636.03 of the $904.50 from the bond fund's units ($904.50 times 863.55/1,228.05) and $268.47 from the switched
fund's, so the booked line was nil while the capital property calculator's, from the trades, was $268.47, and
HouseholdIncome.filed's assertion named it.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.accounts.invest.nominal.harvestedLoss` 863.55
-> 863.54; `years[year=2027].household.accounts.invest.nominal.investments.bonds.value` 6961.95 -> 6961.96;
`years[year=2027].household.accounts.invest.nominal.investments.bonds.adjustedCostBase` 7326.45 -> 7326.46;
`years[year=2027].household.taxes.p1.nominal.income.sharesGainOrLoss` 40.95 -> 40.96.
