Checked by hand (2026-11-11), worked from the law before the engine ran: a closing corporation's pay-up is a dividend on
the shares of each class, what the class is paid less the paid-up capital it reduces (ITA s. 84(2): "the corporation
shall be deemed to have paid at that time a dividend on the shares of each particular class", the distribution "exceeds
the amount, if any, by which the paid-up capital in respect of the shares of that class is reduced"), each holder's by
their shares of the class; the refund on it (s. 129(1)(a)(ii)) and each connected holder's Part IV (s. 186(1)(b))
follow; read in src/test/resources/law/.

OpCo, in the family group, holds $100,000 of cash (no income, no returns) and opens with $20,000 of non-eligible RDTOH,
no CDA, GRIP or eligible RDTOH. It has two common classes, 100 shares each, both voting: class A with $90,000 of paid-up
capital, all held by HoldA (their cost to it $90,000), class B with none, all held by HoldB (cost nil). Alex holds HoldA
and HoldB. OpCo closes on June 30, 2026; no holder owns 90% of each class, so s. 88(1) doesn't apply and s. 84(2) does.

- OpCo pays up its cash and the refund the pay-up brings, $100,000 + R, every share alike (the closing's terms: both
  classes common), so each class $50,000 + R/2. Class A's reduces its paid-up capital by all of it (less than its
  $90,000), so no dividend on class A; class B's is all a dividend, non-eligible (no CDA or GRIP). R = min(38⅓% ×
  ($50,000 + R/2), $20,000) (s. 129(1)(a)(ii)(A); no eligible RDTOH): 38⅓% × ($50,000 + $10,000) = $23,000 ≥ $20,000, so
  R = $20,000, all of the RDTOH.
- OpCo's 2026 net tax is the refund, −$20,000, settled at its close; it pays up $120,000: HoldA $60,000 of capital
  returned, HoldB a $60,000 non-eligible dividend. Its RDTOH closes at nil.
- HoldB: the dividend is deducted (s. 112(1)); connected (it holds half the votes and value, s. 186(4)(b)), its Part IV
  is its share of OpCo's refund, $20,000 × $60,000 / $60,000 = $20,000 (s. 186(1)(b)), added to its non-eligible RDTOH.
  HoldA: no dividend, no Part IV; the capital returned is its shares' proceeds (s. 54 "proceeds of disposition" (j)),
  $60,000 against their $90,000 cost.
- Sharing the pay-up by shares of all classes, as the projection did before, returned the whole $90,000 of paid-up
  capital ($45,000 to each) and deemed only $10,000 + R a dividend (R = $6,216.22, as corporation-close-paid-up-capital
  has it), half to each holder.

Not checked by hand: 2027 (Alex's death and the holding companies' values at it).

Once the engine ran: it agreed with every figure above.
