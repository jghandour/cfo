Checked by hand (2026-11-15), worked from the law before the engine ran: a wound-up subsidiary's last year reworked
after its losses went to its parent moves the parent's losses, not the subsidiary's (s. 88(1.2), s. 40(3.3), (3.4), s.
111(1)(b), read in src/test/resources/law/).

SubCo, wholly owned by HoldCo (Alex's), closes on December 31, 2026, wound up into HoldCo under s. 88(1). It holds
$10,000 of cash, a fund worth $100,000 at a cost of $80,000 and $80,000 of XEQT at a cost of $140,000; HoldCo $100,000
of cash. No returns, no loss harvesting, no inflation (corporate-rework-wound-up-subsidiary with the fund's cost
$80,000).

- 2026, SubCo as filed: February 1 sells the fund, a $20,000 gain; December 20 sells its XEQT, a $60,000 loss: net
  allowable capital loss $20,000 (½ × $40,000), a $20,000 net capital loss, no tax. Wound up into HoldCo, the loss is
  HoldCo's for its years beginning after the winding-up began (s. 88(1.2)): HoldCo opens 2027 with $20,000 of net
  capital losses, SubCo with none.
- January 10, 2027: HoldCo, affiliated with SubCo, buys $80,000 of XEQT within 30 days of the sale and holds it: SubCo's
  loss is nil (s. 40(3.3), (3.4)(a)). SubCo's 2026 is reworked: a $20,000 gain, $10,000 taxable, and no net capital
  loss. The $20,000 of loss the rework takes away is the one HoldCo took: HoldCo's 2027 net capital losses come to nil
  (`tax.netCapitalLosses`, Schedule 4's), and SubCo's stay nil in every later year. Before this change the rework moved
  SubCo's own losses, nil since the winding-up, to −$20,000 (and on in its later years' requests), while HoldCo kept its
  $20,000: the projection was refused (400), SubCo's 2027 request carrying the negative losses (confirmed by running the
  scenario with the change taken out).

Not checked by hand: the rework's tax (SubCo's Part I on the $10,000 and its refund, HoldCo's Part IV on it), HoldCo's
other figures, Alex's.
