Checked by hand (2026-11-23), worked from the law before the engine ran (s. 88(1.1)(e), 111(5)(a), read in
src/test/resources/law/): wind-up-subsidiary-property-bumped's corporations, OpCo carrying $10,000 of non-capital
losses.

HoldCo last acquired control of OpCo (`lastAcquiredControl`), and OpCo's losses pass to it on the winding-up (s.
88(1.1)(c), (d): nothing in OpCo's last year uses them). Where control of the subsidiary "has been acquired ... at any
time whatever", (e) lets the parent deduct a loss of a year ending before then only against the income of the business
it came from, carried on throughout the year for profit (111(5)(a) for the subsidiary's own); the request doesn't say
when control was acquired or which business a loss came from, and the engine doesn't model the streaming
(docs/model/corporate-tax.md, Scope), so `lastAcquiredControl` is refused once the year shows non-capital losses
passing. OpCo's net capital losses would pass untouched by this: a loss restriction event at the acquisition already
expired those of its earlier years (s. 111(4)(a)), which its opening as filed shows.

Once the engine ran: it refused as above, the fields named.

2026-11-30: the subsidiary entry leaves out its `sharesAdjustedCostBase` and `dividendsReceived` (and `holdings`): the
subsidiary's wind-up lists the parent by class, whose holdings there give them (review SHOULD 4, one fact in one place).
No figure moved.
