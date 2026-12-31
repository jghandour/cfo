# A 21-year deemed disposition whose gain s. 75(2) makes the contributor's

Worked from the law before the engine ran (2026-11-11). family-trust-21-year-disposition's plan (the trust, created June
30, 2006, Sam its beneficiary, holds all 100 of OpCo's common shares, cost $100; OpCo holds $60,000 of cash; the plan
runs 2026 and 2027, Alex dying December 31, 2027), with the shares bought by a $100 gift Alex made on June 30, 2006 on
terms that let Alex decide who receives it (`contributorDetermines`): s. 75(2)(a)(ii). Alex is a taxpayer in the plan,
resident in Canada and alive on the day.

## The deemed disposition (s. 104(4)(b))

- As there: June 30, 2027, at fair market value, $60,000 (OpCo wound up the day after December 31, 2026), a $59,900.00
  gain, its taxable capital gain $29,950.00 (s. 38(a)).
- s. 75(2): "any taxable capital gain ... from the disposition of the property or of property substituted for the
  property" is deemed Alex's while Alex exists and is resident in Canada. The shares were substituted for Alex's gift
  (s. 248(5)), the only contribution, so all of it: a $59,900.00 capital gain on Alex's 2027 return on June 30, taxable
  $29,950.00 (T1 line 12700, Schedule 3). It isn't the trust's: its 2027 T3 has no gain and no tax (no minimum tax
  either: nothing in its income).
- TRUST_21_YEAR_DISPOSITION still says the day falls in the plan; the tax it adds to the T3 is nil.

## Alex's 2027 return

- As family-trust-rollout-contributor-gain's (the same people, the same $29,950.00 its only income): federal tax nil
  (under the basic personal amount's and the eligible dependant amount's credits), Ontario's nil after its tax
  reduction, the Ontario Health Premium $300.00 (6% of $9,950, capped). Total tax $300.00.

## At Alex's death

- The trust's shares count in the heirs' figures as the family's: `familyShares` $60,000.00 (the trust owes no T3 tax);
  `toHeirs` $65,261.50 (family-trust-21-year-disposition's before the trust's tax) less Alex's $300.00: $64,961.50.

The engine agreed with every figure above.

## 2026-11-11: the 21-year warning says what s. 75(2) attributes

TRUST_21_YEAR_DISPOSITION's message said the gain "is kept and taxed in the trust"; here s. 75(2) makes all of it the
contributor's, so it now says the gain is the contributors', on their returns, the trust keeping none (its amount, the
tax it adds to the trust's, nil as before). Re-recorded: the message only.
