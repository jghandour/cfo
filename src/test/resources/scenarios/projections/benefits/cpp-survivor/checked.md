Checked by hand (2026-11-01), the scenario review, from the CPP Act s. 57, 58(2)(c), 65.1 and 72
(src/test/resources/law/): a survivor's pension from Service Canada's estimates, to a survivor with a retirement pension
of their own.

Alex (born January 1, 1955) and Sam (born January 1, 1958), a couple, each with the CPP from 65 on Service Canada's
estimate: Alex $12,000 a year ($1,000.00 a month), Sam $6,000 ($500.00). `cppSharing`; no inflation. Alex dies December
31, 2026, Sam December 31, 2027.

- 2026, shared (s. 65.1): with no union start the period of cohabitation is the whole joint contributory period, so each
  receives half of the two pensions: ($1,000 + $500) / 2 = $750 a month, $9,000 each.
- The sharing ends with the month of Alex's death (s. 65.1(11)(a)): from January 2027 Sam's own $500, $6,000.
- The survivor's pension from the month after the death (s. 72(1)), Sam 69 with a retirement pension (s. 58(2)(c)): C =
  60% of Alex's base portion, $600; D the lesser of 40% of C ($240) and 40% of Sam's own base portion ($200): $400 a
  month. The ceiling (25% of 1/12 of 2026's MPEA, $1,441.25, less Sam's own $500) isn't reached. $4,800 for 2027.
- The death benefit: $2,500 for a death after 2018 (s. 57(1)(b)); not the $5,000 of s. 57(1.2), Alex having received a
  retirement pension. Paid to Sam with the first survivor's payment (docs/model/cpp.md).
- No tax either year (each under the basic personal amount).

The sales tax credits and the chequing and estates they reach are regression values, not checked here.

Updated for 2027 reference data (2026-12-21): `years[year=2027].household.governmentPensions.p2.nominal.cpp.retirement`
6000 -> 6162; `years[year=2027].household.governmentPensions.p2.nominal.cpp.survivor` 4800 -> 4929.6.
