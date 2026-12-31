# A funding draw on a class the trust holds half of, its part paid on half to a corporate beneficiary

Worked from the law before the engine ran (2026-12-04): ITA s. 104(6)(b), (13)(a), (19), (24), s. 112(1), s. 186(1)(b),
(2), (4)(a), s. 251(1)(b), (2)(b), s. 248(25)(a), read in src/test/resources/law/. The 2026 figures below; 2027 (Alex
dies December 31) is the engine's.

Alex (born 1966, retired January 1, 2026, dying December 31, 2027; no other income) spends $30,000 a year, drawn on
January 1 from OpCo's non-eligible dividends, his only source (no inflation or returns; Ontario). OpCo carries on no
business (no TOSI: no related business), holds $500,000 of cash and has no refundable tax; its 100 common shares are
held 50 by Alex and 50 by the family trust (created January 1, 2026, EQUAL), whose beneficiaries are Alex and HoldCo,
all of whose shares Alex holds. HoldCo has no cash.

## The draw

- A dividend on the common shares is paid on each share alike: half to Alex, half to the trust. The trust pays its half
  out the day it's received, half to each of Alex and HoldCo (EQUAL: HoldCo is neither OpCo nor a holder of its shares,
  the owner's decision 3). Paid in the year (s. 104(24)), each part is its beneficiary's income (s. 104(13)(a)),
  designated non-eligible (s. 104(19)).
- The household needs $30,000 on January 1 and receives three quarters of a dividend D (Alex's half and half the
  trust's): 3D/4 = $30,000, so D = $40,000. HoldCo's quarter, $10,000, leaves the household as a dependant's part would
  (the owner's decision 2: paid by the allocation like any receipt).
- No 2026 tax is paid in 2026: Alex has no instalment history, his 2026 balance due April 30, 2027.

## 2026

- OpCo: cash $500,000 - $40,000 = $460,000. No dividend refund (no refundable tax).
- The trust's T3: $20,000 of non-eligible dividends received, all paid out and designated, $10,000 to each of Alex and
  HoldCo (`recipientId` holdco), deducted (s. 104(6)(b)): taxable income nil, no tax.
- HoldCo: $10,000 into its cash on January 1, the day of the draw (CorporateFlow.FromTrust, in step with the household).
  Its return: a $10,000 taxable dividend from OpCo on the trust's share (s. 104(19)), deducted on line 320 (s. 112(1)),
  taxable income nil. OpCo is connected with it: all of OpCo's voting shares belong to persons HoldCo doesn't deal with
  at arm's length (the trust, HoldCo being beneficially interested in it, s. 248(25)(a), s. 251(1)(b); Alex, who
  controls HoldCo, s. 251(2)(b)(i)), so OpCo is controlled by HoldCo (s. 186(2)) and connected (s. 186(4)(a)); Part IV
  is HoldCo's part of OpCo's dividend refund, nil. HoldCo's cash at the year end $10,000.
- Alex's T1: line 12010 $30,000 actual ($20,000 from OpCo, $10,000 through the trust), $34,500 taxable (the 15%
  gross-up), his only income; the tax on it the personal tax calculator's, due in 2027.

The engine agreed with every figure above (Alex's 2026 tax, $300 of Ontario Health Premium, the calculator's).

2026-12-04, the batch 6 merge: HoldCo's `dividendsReceived` now holds the non-eligible dividends the trust designated to
it each year (B58, increment 7), and the trust's slips to HoldCo have no gross-up or credit boxes (box 18 a corporation,
increment 7); `engine.tables` lists `CAPITAL_PROPERTY_RULES` in place of `ESTATE_RULES` (the stop-loss rule's (a)(iii)
half, `tax/capital/federal.json`). Re-recorded; no other figure moved.
