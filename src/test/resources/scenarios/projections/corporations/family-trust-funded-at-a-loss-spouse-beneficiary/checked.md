# A gift at a loss to a family trust for the giver's spouse

Worked from the law (2026-11-11), after the engine's first run of the plan had been read only for whether it denied the
loss. Alex and Sam (both born January 1, 1960, die December 31, 2027), spouses since 2000. No returns, inflation nil,
Ontario. Alex holds $40,000 of XEQT at a $60,000 cost. On July 1, 2026 Alex creates a family trust, Sam its only
beneficiary, and gives it the account's holdings. ITA s. 40(1), (2)(g)(i), 53(1)(f), 54 "superficial loss",
69(1)(b)(ii), (c), 251.1(1)(a), (g), (3), (4)(d)(i), read in src/test/resources/law/.

- No rollover: s. 73(1.01)(c)(i) reaches a trust under which the spouse "is entitled to receive all of the income of the
  trust" during their life; a family trust's discretionary beneficiary isn't, so the gift goes at fair market value.
- The gift (s. 69(1)(b)(ii)): Alex disposes of the units for proceeds of their fair market value, $40,000, a $20,000
  loss (s. 40(1)); the trust acquires them at $40,000 (s. 69(1)(c)) that day and still owns them on July 31.
- s. 251.1(1)(g): Sam is a majority-interest beneficiary ((4)(d)(i): the trustees' discretion deemed exercised in Sam's
  favour), and Alex, Sam's spouse, affiliated with Sam by (1)(a) read without (g), is affiliated with the trust
  ((g)(ii); with Sam's interests Alex is one too, "if any" of his own, (3)).
- s. 54 "superficial loss" (a), (b): the trust, affiliated with Alex, acquires the property itself in the 30 days and
  owns it at their end, all of the units sold: the whole $20,000 is superficial, nil (s. 40(2)(g)(i)). Alex's 2026:
  sharesGainOrLoss nil, no net capital loss (without the trusts in the loss rules, a $20,000 loss, $10,000 of net
  capital loss carried).
- s. 53(1)(f): the $20,000 goes to the trust's cost of the units, $60,000 from July 31, 2026 (not in the response: the
  trust sells nothing in the plan and has no s. 104(4) day before its 21st year).

The engine agreed with every figure above.
