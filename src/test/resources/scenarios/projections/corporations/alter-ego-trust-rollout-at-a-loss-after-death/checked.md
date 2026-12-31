# A post-death rollout at a loss to beneficiaries not affiliated with the trust (s. 40(3.3), s. 251.1)

Worked from the law before the engine ran (2026-11-11), for the trust's figures (the T3s and the distribution); the
household's (Sam's returns, the heirs' figures) are read from the engine. Alex (born 1950) settled an alter ego trust on
January 1, 2020; it holds all 100 of OpCo's common shares, cost $60,000. A grandparent outside the plan gave the trust
$100 that day, which bought the shares, on terms that let them decide who receives it (`contributorDetermines`, s.
75(2)(a)(ii)). Alex has the income interest; Sam (Alex's spouse, born 1960) and Kit (an adult dependant) are capital
beneficiaries only, their `interestValue`s left out. OpCo holds $75,000 of investments at a $75,000 cost losing 20% a
year, no income. Alex dies December 31, 2026; Sam lives to 2030. On March 31, 2028 the trust distributes half the shares
to Sam and half to Kit.

## Alex's death (December 31, 2026)

- s. 104(4)(a): deemed disposed of at fair market value at the end of the day, valued at the year's end: OpCo wound up
  with its investments at $75,000 x 0.8 = $60,000, no tax (a capital loss, no income): $60,000 for the shares. Cost
  $60,000: no gain. Reacquired at $60,000. 2026's T3: nil.

## The distribution (March 31, 2028)

- s. 107(4.1): (a) in satisfaction of their capital interests; (b) s. 75(2) applied to the grandparent's gift (read
  without residence); (c) neither Sam nor Kit is the grandparent or their spouse; (d) the grandparent is taken as living
  (docs/model/trusts.md, Conventions). So s. 107(2.1): fair market value. s. 107(4) no longer reaches it (after the
  death).
- Valued at the year end before (December 31, 2027): $60,000 x 0.8 = $48,000. Each half: proceeds $24,000, cost $30,000,
  a $6,000 loss; $12,000 in all. Sam's and Kit's cost $24,000 each (s. 107(2.1)(b)).
- s. 40(3.3), (3.4)(a): a loss is nil only where the beneficiary is affiliated with the trust. s. 251.1(1)(g): a person
  and a trust are affiliated where the person is a majority-interest beneficiary, or affiliated with one. s. 251.1(3):
  one whose interests, with those of persons affiliated with them, are worth more than 50% of all the interests in its
  income ((a)) or capital ((b)). (a): Alex, the only income beneficiary, is dead; Sam and Kit hold none. (b): Sam and
  Kit, the capital beneficiaries alive on the day, values left out, an equal share each (the convention): 50% each.
  Sam's spouse on the day: none (Alex died); individuals are affiliated only with a spouse ((1)(a)), so Kit isn't with
  Sam. Neither is more than 50%: no majority-interest beneficiary, neither affiliated. The loss stands.

## 2028 T3

- Capital losses $12,000, allowable (s. 38(b), 1/2) $6,000; no gains, nothing else: net income nil, tax nil; a net
  capital loss of $6,000 carried forward (s. 111(1)(b)). Before the fix every beneficiary was taken as affiliated: the
  loss nil, $12,000 suspended (s. 40(3.4)(b)).
- 2027's T3: nil.
