Checked by hand: a policy's benefit is paid when the insurer pays the claim (`claimPaidDaysAfterDeath`), not on the
death. Alex dies on December 31, 2026 (born 1966-01-01, life expectancy 60); Sam lives to the end of 2027. Alex's term
policy pays Sam $200,000, its claim paid 45 days after the death: December 31, 2026 + 45 days is February 14, 2027.

- 2026: the policy's premiums only, $100 a month on the 15th from January 15 to December 15 (premiums end at the death),
  $1,200; nil benefit, so the year's `lifeInsurance` has $0 benefit and its funding sources $0 death benefits. Chequing
  closes at $50,000 − $1,200 = $48,800.
- 2027: the $200,000 benefit, tax-free, on February 14 into the joint chequing account (the cash-flow account): the
  year's `lifeInsurance` benefit and `sources.deathBenefits` are $200,000, $0 premiums.
- Alex's estate at his death: what passes outside it is his half of the joint account at the death, (50,000 − 1,200) /
  2 = $24,400. The $200,000 benefit is Sam's as named beneficiary, never Alex's property.
