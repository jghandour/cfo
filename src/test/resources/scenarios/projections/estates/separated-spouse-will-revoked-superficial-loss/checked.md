Checked by hand when added (2026-11-13), worked from the law before the engine ran.

separated-spouse-will-revoked (its checked.md has Alex's final return and the estate that leaves the household), with an
XEQT account of Alex's ($10,000 of units, cost $15,000), a chequing account of his, and HoldCo, all Alex's (100 common
shares, cost $20,000; $20,000 of cash and an empty XEQT holding). Alex sells the units on November 20, 2026 into his
chequing; HoldCo buys $10,000 of XEQT on November 25 and keeps it. Read: ITA s. 54 "superficial loss", s. 40(2)(g)(i),
s. 53(1)(f), s. 251.1(1)(b)(i), s. 159(1), (2); tax/personal/2026/federal.json and on.json.

- The loss: $10,000 − $15,000 = $5,000. HoldCo acquires identical property within the 30 days after the sale (s. 54 (a))
  and owns it at the period's end, December 20 (b), when Alex, still alive, controls it: affiliated (s. 251.1(1)(b)(i)).
  So the whole loss is superficial, nil (s. 40(2)(g)(i)), added to HoldCo's cost of its units (s. 53(1)(f)): $15,000.
- HoldCo's trades are known only once its year has run, after the household's return is worked out
  (CorporateRun.endYear): Alex's final return is filed with the $2,500 allowable capital loss and reworked at the year's
  end without it. Taxable income $177,500 as filed, $180,000 reworked; both in federal's 26% bracket ($117,045 to
  $181,440, the basic personal amount whole below $181,440) and Ontario's 12.16% ($150,000 to $220,000), Ontario's tax
  above both surtax thresholds ($5,818, $7,446: 56% of the rest), the health premium $750 at both. The rework's tax:
  $2,500 × (26% + 12.16% × 1.56) = $2,500 × 44.9696% = $1,124.24. The return as reworked is
  separated-spouse-will-revoked's, $55,116.52 (the exact T1); as filed $53,992.29.
- Whose to pay: Alex's estate left the household at the death (no one in the plan takes under the will). The
  reassessment is of the deceased's return, and the legal representative pays it out of the estate (s. 159(1), (2)), as
  it paid the final return's balance: the household's chequing pays none of it (2027's taxSettled nil), and the estate's
  heirs outside the plan receive $1,124.24 less than they would with the loss allowed. The reassessed tax shows in
  2027's row (reassessedTax), as a rework is reported in the year after it's known.
- HoldCo's shares: Alex's estate holds them at the death, deemed sold at their value (s. 70(5)); worked out by the
  shares at death calculator (below).

The engine then ran and agreed: 2026's personalTax $53,992.29, 2027's reassessedTax $1,124.24, 2027's taxSettled and
shortfall nil, Alex's afterTaxEstate $1,124.24 under what the engine gave before the fix ($1,023,356.95, the household's
chequing then paying the $1,124.24 with a shortfall). The shares' figures (worked out as the shares at death
calculator's way: HoldCo's units cost $15,000 with the superficial loss added and are worth $10,000, so its wind-up has
a loss; LOSS_CARRY_BACK, sharesFinalReturnTax −$4,496.96, sharesEstateTax $1,847.73) and the rest recorded as run: they
are the shares at death calculator's, not this check's.
