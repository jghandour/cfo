Checked by hand (2026-11-01), from the CPP Act s. 2(2), 8(1), 12(1)(c), 12(1.1)(b), 17(b), 17.1(b), 19(b), 53(1),
53.1(1), 53.2(1) and 59.1 and the Income Tax Act s. 60(e), 118.7 (src/test/resources/law/), before the engine ran: an
election to stop contributing made in January.

Alex (born January 1, 1961) has had the CPP since February 2024 (63) and works at $8,500 a month to December 2026,
electing to stop contributing (CPT30) as soon as 65 and the pension allow: the plan dates the election in January 2026,
the month of the 65th birthday, and it takes effect February 1 (s. 12(1.1)(b)), so January's pay is contributory and the
rest isn't (s. 12(1)(c)). No inflation or wage growth; Alex dies December 31, 2027.

- 2026's maximums and basic exemption, in the year the election is made (s. 17(b), 17.1(b), 19(b), despite (a)): "the
  number of months in the year before the election is made", none for an election made in January. The YMPE, the YAMPE
  and the exemption are nil.
- CPP on January's pay (s. 8(1)): the contributory salary less the nil exemption, at most the nil maximum less it: nil,
  base, first and second additional (was $387.21: $293.29 + $59.25 + $34.67 on one month's maximums). The year's payroll
  deductions are EI's alone, $1,123.07.
- The return: no enhanced CPP deduction (s. 60(e), line 22215: was $93.92), so net and taxable income are $112,272.00;
  no base CPP credit (s. 118.7, line 30800: was $293.29). Federal tax up $93.92 × 20.5% + $293.29 × 14% = $60.31
  ($60.32, each return to the cent); Ontario's up $93.92 × 11.16% + $293.29 × 5.05% = $25.29 and its 20% surtax $5.06,
  $30.36 to the cent: $90.68 in all, $25,056.59.
- The post-retirement benefit for 2026 (s. 59.1): A is s. 53(1)'s, 53.1(1)'s and 53.2's least of the pay and the nil
  maximums: nil, so none is paid from 2027 (was $5.05 a month, on one month's maximums; $6.06 before that, on the whole
  year's).

The oddity: January's pay is contributory but counted in no month's maximum, so it bears nothing (docs/model/cpp.md).
The pension ($856.00 a month, as cpp-post-retirement-benefit checks it), the withholding and the cash are regression
values, not checked here.
