# A person's loss on a closing corporation's shares held 5% or less since before the plan: the capital dividends before it left out (s. 112(3.01))

Worked from the law before the engine ran (2026-12-04). ITA s. 54 "proceeds of disposition" (j), 84(2), 112(3)(a),
(3.01), (6.1), 251(1), read in src/test/resources/law/.

OpCo has 100 common shares, their paid-up capital $100. Alex holds 4 of them, acquired on March 1, 2015 (`ownedSince`),
their cost $10,000; before the plan he received $3,000 of capital dividends and $1,000 of taxable dividends on them.
Pat, in the plan but related to no one, holds the other 96, their cost $96. OpCo holds $100 of cash, has no capital
dividend account and earns nothing, and closes on June 30, 2026, in the plan's first year.

## The winding-up

- OpCo distributes its $100: the paid-up capital, $4 on Alex's shares, $96 on Pat's; no s. 84(2) dividend.
- Alex's 4 shares cancelled: proceeds $4 (s. 54 (j)), cost $10,000: a $9,996 loss before s. 112(3).

## s. 112(3)(a), (3.01)

- Every dividend Alex received on the shares is a qualified dividend ((6.1)(a): none under s. 84(3)).
- (3.01)(a): Alex and those not at arm's length with him (s. 251(1): Pat is unrelated) own 4 of the 100 shares, 4%, 5%
  or less of the only class, as the plan has the holders at its start (the dividends before the plan come without their
  days).
- (3.01)(b): owned since March 1, 2015, throughout the 365 days ended immediately before June 30, 2026. The plan's start
  isn't his acquisition: read from it, (b) would fail until January 1, 2027.
- (i) the capital dividends received on the shares, but those (3.01) leaves out: $3,000 left out, nil.
- (ii) the loss less the taxable dividends received on them: $9,996 less $1,000, $8,996.
- The lesser, nil, comes off: the loss stays $9,996.

## 2026 T1

- Schedule 3 line 13200: -$9,996 (were the shares read as acquired at the plan's start, (b) failing: -$6,996).

Not checked by hand: the years after the closing (Alex's and Pat's deaths in 2028).

Once the engine ran: it agreed with every figure above.
