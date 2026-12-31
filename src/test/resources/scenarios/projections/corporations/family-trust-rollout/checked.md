# A family trust's rollout before its 21-year day

Worked from the law before the engine ran (2026-11-11). The plan of family-trust-21-year-disposition (the family trust,
created June 30, 2006, Sam its beneficiary, holds all 100 of OpCo's common shares, their adjusted cost base $100; OpCo
holds $60,000 of cash earning nothing and pays no dividends; the plan runs 2026 and 2027, Alex alive through 2027;
Ontario), with a rollout: on March 31, 2027 the trust distributes all its OpCo shares to Sam, a beneficiary with a
capital interest, in satisfaction of it.

## The rollout

- s. 107(2): a personal trust (an inter vivos trust whose interests weren't bought, s. 248(1)) distributes property to a
  beneficiary, a resulting disposition of their capital interest: (a) the trust is deemed to dispose of the shares for
  their cost amount to it immediately before, $100 (capital property: its adjusted cost base, s. 248(1) "cost amount"
  (d)), so no gain; (b) Sam acquires them at $100 (the specified percentage of nil: a capital interest in a personal
  trust costs nil, s. 107(1.1)).
- s. 107(4.1) doesn't take it away: no property of the trust was ever contributed on s. 75(2)'s conditions (the plan
  lists no contribution). s. 107(5): Sam is resident in Canada.

## The 21-year day

- s. 104(4)(b): at the end of June 30, 2027 the trust is deemed to dispose of each capital property it holds then; it
  holds none (distributed March 31), so no gain.

## T3s

- 2026 and 2027: no income, no gain, no tax. No TRUST_21_YEAR_DISPOSITION warning (family-trust-21-year-disposition's
  $19,349.00 is gone).

## At Alex's death (December 31, 2027)

- Sam holds the shares from March 31, 2027: a dependant's shares count in the heirs' figures as the family's
  (`familyShares` $60,000, OpCo's cash; docs/model/shares-at-death.md), as the trust's would.
