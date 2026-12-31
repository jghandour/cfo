Checked by hand when added (2026-11-20), from the request and the projection's rule before the engine ran:
explained-corporate-instalment-paid-in-january with Alex dying a year earlier, on December 31, 2028 (life expectancy
50), and the estate winding HoldCo up two days after (`corporationsWoundUpDaysAfterLastDeath`), on January 2, 2029. A
wind-up's short year pays what falls due on its day or after the day before, last year's instalments carried past
December 31 among them (docs/model/projection.md, Flows; docs/model/shares-at-death.md, Conventions). Before the fix the
short year dropped the carried instalment with its own past the taxation year, so the $2,500 was neither paid nor owed
and the wind-up paid it out.

2028 is the explained scenario's year, worked there: eleven instalments of $2,500 paid in the year's run ($27,500, each
by a sale of $2,500 costing $500, gaining $2,000), $100,000 realized on purpose on December 31, Schedule 6 $122,000, net
tax $30,602, its balance $602 (`taxOwing`, due February 28, 2029) and the twelfth instalment, December 31's payable
January 2, 2029 (a Sunday, then New Year's Day: Interpretation Act s. 26), owed at the year end (`taxInstalmentsOwing`
$2,500). Net assets at its end: investments $972,500 (cost $294,500) − $602 − $2,500 = $969,398, the value at death.

The wind-up's short year runs January 1 to the day before January 2, 2029. Both the balance (February 28) and the
instalment (January 2) fall on the wind-up's day or after, so each is paid January 1, each by selling investments that
day: the cost base is $294,500 / $972,500 of the value, and a proportional sale keeps that ratio, so the $2,500 sale
costs $757.07 ($757.0694), a gain of $1,742.93, and the $602 sale $182.30 ($182.3023), a gain of $419.70, in whichever
order. What's left, $969,398 at a cost of $293,560.63, is distributed on the wind-up (s. 69(5)), a gain of $675,837.37.
The year's gains are $419.70 + $1,742.93 + $675,837.37 = $678,000.00, as they were with the instalment unpaid ($419.70 +
$677,580.30 on $971,898 at $294,317.70), so the wind-up year's tax, CDA, RDTOH and refund are unchanged, and the payout
falls by the instalment alone: the estate's `shares` $924,500 − $2,500 = $922,000. That is the value at death
(`sharesGain`, the shares' cost nil), worked as a wind-up from December 31 with the instalment owed, which was $922,000
before the fix too: the payout had been $2,500 above it.

The engine then ran and agreed: `shares` and `secondaryWill` $922,000, `sharesGain` $922,000 unchanged; the shares' tax
in the estate (`sharesEstateTax`, the loss carry-back's) and what's left to the heirs follow from the payout.

Regression only, not worked by hand: the wind-up's T2 itself, the way chosen for the shares and its taxes (the shares at
death and estate income tax calculators', each checked by its own model), and what's left to the heirs.
