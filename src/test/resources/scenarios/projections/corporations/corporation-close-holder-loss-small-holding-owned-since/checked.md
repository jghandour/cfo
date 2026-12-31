# A holder corporation's loss on a closing corporation's shares held 5% or less since before the plan: the dividends before it left out (s. 112(3.01))

Worked from the law before the engine ran (2026-12-04). ITA s. 54 "proceeds of disposition" (j), 84(2), 88(1),
112(3)(b), (3.01), (6.1), 251(1), (2), read in src/test/resources/law/.

OpCo has 100 common shares, their paid-up capital $100. HoldA, Alex's (he holds all its shares), holds 4 of them,
acquired on March 1, 2015 (`ownedSince`), their cost $10,000; before the plan it received $3,000 of taxable dividends
deductible under s. 112 on them (`dividendsReceivedBefore`). Pat, Alex's common-law partner until June 1, 2020 and
related to no one since (s. 251(6)(b)), holds the other 96, their cost $96. OpCo holds $100 of cash, has no pools and
earns nothing, and closes on June 30, 2026, in the plan's first year.

## The winding-up

- OpCo distributes its $100: the paid-up capital, $4 on HoldA's shares, $96 on Pat's; no s. 84(2) dividend. s. 88(1)
  doesn't apply (HoldA owns less than 90% of the class).
- HoldA's 4 shares cancelled: proceeds $4 (s. 54 (j)), cost $10,000: a $9,996 loss before s. 112(3).

## s. 112(3)(b), (3.01)

- The dividends before the plan were received on the shares, not under s. 84(3): qualified dividends ((6.1)(a)).
- (3.01)(a): HoldA and those not at arm's length with it (Alex, who controls it, s. 251(2)(b)(i); Pat is related to
  neither) own 4 of the 100 shares, 4%, as the plan has the holders at its start.
- (3.01)(b): owned since March 1, 2015, throughout the 365 days ended immediately before June 30, 2026.
- So the $3,000 is left out: the loss stays $9,996 (were the shares read as acquired at the plan's start, (b) failing,
  $6,996).

## 2026

- HoldA's `sharesGainOrLoss` (T2 Schedule 6's shares part): -$9,996; its allowable half meets no gain.
- Alex and Pat: Pat's proceeds $96 against a $96 cost, nil.

Not checked by hand: the years after the closing (Alex's and Pat's deaths in 2028).

Once the engine ran: it agreed with every figure above.
