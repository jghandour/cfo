Worked from the law before the engine ran (2026-12-07): the shares' figures; the returns' tax is the personal tax
calculator's (its model checks it). ITA s. 70(5), (6), (6.2), 112(3), 111(1)(b), (2), (8), read in
src/test/resources/law/.

The plan is estates/shares-elected-at-first-death with Alex's 100 common shares of HoldCo costing him $300,000 and all
100 elected out of the spousal rollover (s. 70(6.2)). HoldCo holds cash alone, earning nothing, and pays $20,000 a June
30 (non-eligible): to Alex in 2026 and 2027, to Sam after.

- Alex's death, December 31, 2027: HoldCo holds $200,000 − 2 × $20,000 = $160,000, the shares' value (the route-free
  wind-up pays its one class all of it). The 100 elected are deemed sold for $160,000 (s. 70(5)(a)) at their cost of
  $300,000: a $140,000 loss. s. 112(3)(a) takes off the lesser of the capital dividends received on the shares (none:
  the $40,000 Alex received were taxable) and the loss less the taxable dividends: nil. So line 13200 of his 2027 final
  return is −$140,000, a $70,000 allowable capital loss, which no taxable capital gain of the year absorbs: his 2027 net
  capital loss (s. 111(8)).
- The loss on the final return: for the year of death and the year before, s. 111(2)(a) reads s. 111(1)(b) as every net
  capital loss not claimed in another year, deductible against any income (line 25300), less no s. 110.6 deduction (none
  claimed, s. 111(1.1)(b) as (2)(b) reads it). His only other income is the dividends, grossed up to $23,000 a year, so
  the $70,000 can take 2027's taxable income and 2026's to nil, $24,000 left unclaimed.
- Sam's cost from 2028: $160,000 (s. 70(5)(b)). Her death, December 31, 2029: HoldCo holds $160,000 − 2 × $20,000 =
  $120,000, a $40,000 loss on her shares (s. 112(3)(a) takes off none: no capital dividend).

Read after the engine ran, as worked: Alex's 2027 return has line 13200 at −$140,000 (summary.estates[0].sharesGain the
same), $23,000 of the 2027 net capital loss deducted (taxable income nil), and $23,000 carried back to 2026
(years[1].household.lossCarryBacks.p1.netCapitalLosses, 2026's $180 of tax refunded), $24,000 left. Sam's death: line
13200 at −$40,000. Her estate's way and its tax are the calculator's (its model checks them).
