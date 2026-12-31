# A family trust holding its corporate beneficiary pays it none of its own dividends

Checked by hand on 2026-12-04, before the engine ran, from ITA s. 104(6)(b), 104(19), 112(1), 129(1)(a), 129(4)
"non-eligible refundable dividend tax on hand", 186(1)(b), 186(2), 186(4)(a), 248(25)(a) and 251(1)(b),
src/test/resources/law/, with the owner's decision 3 (docs/model/trusts.md, Decisions: a corporation takes no part of a
dividend from itself or from a corporation holding its shares).

The family trust holds all of OpCo's and all of HoldCo's shares. OpCo starts 2026 with a $30,667 NERDTOH and pays the
trust a $90,000 non-eligible dividend on June 30; HoldCo pays the trust a $20,000 non-eligible dividend the same day out
of its $50,000 of opening cash. The trust's allocation is EQUAL between Alex and HoldCo.

- OpCo's $90,000: $45,000 each to Alex and HoldCo (HoldCo is neither OpCo nor a holder of its shares).
- HoldCo's $20,000: all to Alex, HoldCo taking no part of its own dividend (the owner's decision 3, EQUAL sharing among
  the others).
- The trust deducts $110,000 (s. 104(6)(b)) and designates each payout non-eligible (s. 104(19)): Alex's slip box 23
  $65,000, HoldCo's box 23 $45,000 with boxes 32 and 39 blank (box 18 a corporation, T4013).
- OpCo's dividend refund: the lesser of $30,667 and 38 1/3% of $90,000, $34,500: $30,667 (s. 129(1)(a)).
- HoldCo: a $45,000 taxable dividend on OpCo's share, line 320 $45,000 (s. 112(1)); connected through the trust (s.
  186(2), (4)(a); HoldCo not at arm's length with the trust, s. 251(1)(b), 248(25)(a)): Part IV $30,667 × $45,000 ÷
  $90,000 = $15,333.50, $15,334 on Schedule 3's whole dollars, into its NERDTOH (s. 129(4)). Its own $20,000
  non-eligible dividend earns a refund of the lesser of 38 1/3% × $20,000 = $7,666.67 and its NERDTOH of $15,334 (s.
  129(1)(a)(ii)): $7,666.67, $7,667 on the return's whole dollars (as B30's Part IV). Its `dividendsReceived` $45,000
  non-eligible.

The engine then ran and agreed with every figure above.
