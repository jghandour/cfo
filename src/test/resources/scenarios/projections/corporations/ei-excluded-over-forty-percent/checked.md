# EI excluded: more than 40% of the voting shares, or related without the Minister's determination

Four salaries from the plan's corporations, each $5,000 monthly in 2026 (January 31 to December 31, twelve pays), none
with `eiExempt` ticked. Alex and Sam are the plan's couple. Alex holds all 100 voting shares of OpCo and 60 of
SharedCo's 100, Sam the other 40. OpCo pays Alex (`deemedAtArmsLength` set) and Sam (`deemedAtArmsLength` set); SharedCo
pays Alex and Sam (neither set). Worked from the Acts before the engine ran (2026-12-14); this scenario pins the EI
premiums, the figure the rules move; the rest of the projection is the calculators' and its regressions'.

EI Act s. 5(2): insurable employment does not include "(b) the employment of a person by a corporation if the person
controls more than 40% of the voting shares of the corporation" nor "(i) employment if the employer and employee are not
dealing with each other at arm's length". s. 5(3): for (i), arm's length is "determined in accordance with the Income
Tax Act", and "if the employer is ... related to the employee, they are deemed to deal with each other at arm's length
if the Minister of National Revenue is satisfied" ((b)). ITA s. 251(1)(a): related persons are deemed not to deal at
arm's length; s. 251(2)(b): a corporation is related to "(i) a person who controls the corporation, if it is controlled
by one person, ... or (iii) any person related to a person described in" (i); s. 251(2)(a): individuals connected by
marriage are related. Each corporation is controlled by Alex alone (100, and 60 of 100: more than half the votes), so
each is related to Alex ((i)) and to Sam, Alex's spouse ((iii)). (b) attributes nothing: Alex's shares are not Sam's.
2026's EI: 1.63%, the maximum insurable earnings $68,900; the employer's premium 1.4 times (s. 68).

- Alex from OpCo: 100 of its 100 voting shares, more than 40%: excluded by (b), the Minister's determination
  notwithstanding ((b) has no deeming). Nil.
- Alex from SharedCo: 60 of 100, more than 40%: excluded by (b). Nil.
- Sam from SharedCo: 40 of 100, exactly 40%, not more: (b) doesn't apply; related to SharedCo and not deemed at arm's
  length, so excluded by (i). Nil.
- Sam from OpCo: no shares of it, so not (b); related to OpCo, but deemed at arm's length by the Minister's
  determination (s. 5(3)(b)): insurable. Each pay $5,000 × 1.63% = $81.50, the year $978.00 (box 18) on $60,000 (box 24,
  under the maximum); the employer's premium $81.50 × 1.4 = $114.10 a pay, $1,369.20 the year (in OpCo's remittances,
  not shown apart).

The returns' line 31200: Alex nil (`years[0].household.taxes.alex.nominal.federalCredits.eiPremiums` 0), Sam $978.00
(`years[0].household.taxes.sam.nominal.federalCredits.eiPremiums`), OpCo's alone.

Before the rules each of the four salaries paid $978.00, its employer $1,369.20.
