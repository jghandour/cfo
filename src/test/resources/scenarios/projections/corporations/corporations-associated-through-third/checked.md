# Two corporations associated only through a third (s. 256(2))

Worked from the law before the engine ran (2026-11-12). ITA s. 256(1), (1.2), (2), s. 251(2), s. 125(1), (2), (3), s.
123, s. 123.4, s. 124, read in src/test/resources/law/; CRA's IT-64R4 ¶ 8 (two otherwise unassociated corporations
associated with the same third corporation are deemed associated with each other) and folio S1-F5-C1 ¶ 1.21 (s. 251(3)'s
counterpart for related corporations), stored in src/test/resources/forms/.

Alex and Sam are spouses. Alex owns all 100 common shares of A Co, Sam all 100 of B Co; C Co's 100 common shares are
Alex's 70 and Sam's 30. A Co earns $350,000 of active business income in 2026, B Co $250,000, C Co nothing. None holds
shares of another.

## Association in 2026

- A Co and C Co: each is controlled by Alex (a majority of the votes, s. 256(1.2)(c)), so they're associated (s.
  256(1)(b)).
- B Co and C Co: B Co is controlled by Sam, C Co by Alex, the two related (s. 251(2)(a), (6)(b): married), and Sam owns
  30 of C Co's 100 common shares, 25% or more of a class (not a specified class), so they're associated (s. 256(1)(c)).
- A Co and B Co, by s. 256(1) alone: neither controls the other (a); no one person or group controls both (b), (e)'s
  groups being Alex alone and Sam alone; (c) and (d) need the controller of one to own 25% or more of a class of the
  other's shares, and Alex owns none of B Co's, Sam none of A Co's, directly or through a corporation (s. 256(1.2)(d):
  neither holds shares of another corporation, C Co holds none either), and spouses aren't deemed to own each other's
  shares (s. 256(1.3) deems a minor child's to a parent, not a spouse's). So they aren't associated under s. 256(1).
- s. 256(2)(a): each is associated with the same third corporation, C Co, at the same time, so A Co and B Co are deemed
  associated. (b)(i) doesn't undo it for s. 125: C Co is a Canadian-controlled private corporation; nor (ii): C Co makes
  no election. So the three are one associated group for 2026, sharing one $500,000 business limit (s. 125(2), (3)).

## The business limit (s. 125(3), the plan's agreement convention, docs/model/corporate-tax.md)

- No grind: no investment income (s. 125(5.1)(b)) and taxable capital far under $10,000,000 ((a)).
- The group gives no percentages, so the agreement allocates the whole $500,000 to the largest business income first,
  each no more than its own: A Co $350,000 (70%), B Co the $150,000 left (30%), C Co nothing (0%).
- Small business deduction (s. 125(1)): the least of active business income and the business limit: A Co $350,000, B Co
  $150,000.
- Federal Part I tax: 38% (s. 123), less the 10% abatement (s. 124), less the 13% general rate reduction on what isn't
  eligible for the small business deduction (s. 123.4), less 19% on what is (s. 125(1.1)): 9% on the first, 15% on the
  rest.
  - A Co: 9% x $350,000 = $31,500.
  - B Co: 9% x $150,000 + 15% x $100,000 = $13,500 + $15,000 = $28,500.
  - C Co: nil.
- Without s. 256(2), A Co and B Co would each be in a group with C Co but not with each other, each with its own
  $500,000 limit shared with C Co, which earns nothing: B Co's federal tax would be 9% x $250,000 = $22,500, $6,000
  less.
- Ontario's tax on the same allocation is the corporate tax calculator's (its small business rate changes on July 1,
  2026), checked in its own scenarios; not worked by hand here.

The engine agreed with every figure worked above: Schedule 23 percentages 70% and 30% of a $500,000 limit (C Co none),
small business deductions on $350,000 and $150,000, federal tax $31,500 and $28,500.
