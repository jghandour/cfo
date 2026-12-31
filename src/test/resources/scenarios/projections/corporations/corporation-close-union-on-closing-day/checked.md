Checked by hand (2026-11-11), worked from the law before the engine ran: who is related "immediately before the
winding-up" (ITA s. 88(1)) for a corporation closing on the day its holders' owners marry; read in
src/test/resources/law/.

OpCo, $50,000 of cash, no income, no notional accounts, one common class with no paid-up capital: 95 shares HoldCo's
(cost $95,000; Alex holds HoldCo), 5 SamCo's (cost $5,000; Sam holds SamCo). Alex and Sam marry on January 1, 2027, the
day OpCo closes (its last day). Both live past 2027.

- s. 88(1): HoldCo owns 95% of the only class; the rest must be owned by persons it deals with at arm's length
  immediately before the winding-up. The winding-up begins by OpCo's last day, so immediately before it is the end of
  December 31, 2026: Alex and Sam aren't married, so HoldCo and SamCo aren't related (s. 251(2)(c)) and are taken to
  deal at arm's length. s. 88(1) applies; HoldCo is the parent. (Read in 2027, the marriage made them related, s.
  251(2)(c)(ii), and s. 88(1) didn't apply.)
- OpCo pays up its $50,000 on December 31, 2027 (no tax, no refund, nothing to return): non-eligible dividends, $47,500
  to HoldCo and $2,500 to SamCo, deducted by each (s. 112(1); no Part IV, no refund).
- HoldCo, the parent: no capital returned, so no gain past its cost (s. 40(3)), and the winding-up disposes of its
  shares at their $95,000 cost (s. 88(1)(b)(ii)): no gain or loss. (Without s. 88(1): a $95,000 loss less its $47,500 of
  dividends, $47,500, $23,750 allowable.)
- SamCo: its shares are disposed of for nil, a $5,000 loss less its $2,500 of dividends on them (s. 112(3)(b)), the 2027
  dividend counted (s. 112(3.01): in 2027 SamCo is related to HoldCo, so with it owns all the shares): $2,500, $1,250
  allowable, SamCo's net capital loss carried forward.

Not checked by hand: the years after 2027 (the deaths and the holding companies' values).

Once the engine ran: it agreed with every figure above.
