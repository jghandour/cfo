Checked by hand (2026-11-07), worked from the law before the engine ran: a wound-up corporation's last year reworked the
next January pays no instalments after (ITA s. 157(1) asks them for a taxation year, and it has none after its
winding-up), whatever the rework adds to that year's tax (difference (3) of the reworked opening); s. 40(3.3), (3.4), s.
88(1), read in src/test/resources/law/.

SubCo, wholly owned by HoldCo (Alex's), closes on December 31, 2026, wound up into HoldCo under s. 88(1). It holds
$10,000 of cash, a fund worth $100,000 at a cost of $40,000 and $80,000 of XEQT at a cost of $140,000; HoldCo $100,000
of cash. No returns, no loss harvesting, no inflation.

- 2026, SubCo as filed: February 1 sells the fund, a $60,000 gain; December 20 sells its XEQT, a $60,000 loss: no net
  gain, no tax. It pays up what it has to HoldCo.
- January 10, 2027: HoldCo, affiliated with SubCo (it controls it), buys $80,000 of XEQT, within 30 days of the sale,
  and holds it: s. 40(3.3) applies, SubCo's loss is nil ((3.4)(a)), and as its winding-up is s. 88(1)'s, (3.4)(b)(v)(B)
  doesn't realize it at SubCo's winding-up. SubCo's 2026 is reworked: a $60,000 gain, $30,000 taxable, federal 38⅔% (38%
  less the 10% abatement plus the 10⅔% refundable tax) $11,600, Ontario 11.5% $3,450: $15,050 more, assessed in 2027
  (its 2027 row's `reassessedTax`).
- SubCo has no taxation year after 2026, so no instalments in 2027 or after: its prior Part I and provincial tax are
  none for them. Before this change the rework added its $11,600 and $3,450 to them, the instalment bases (s.
  157(1)(a)(ii)) of a year it doesn't have.

Not checked by hand: HoldCo's years (the loss it takes, Alex's death).

Once the engine ran: SubCo's reworked 2026 also refunds its new $9,200 non-eligible RDTOH (30⅔% × $30,000) on the
pay-up's dividends it paid (s. 129(1)), so its 2026 return comes to $15,050 − $9,200 = $5,850 more (`reassessedTax`,
paid in 2027 as a shortfall: it has nothing left), and HoldCo's Part IV on SubCo's dividends is that refund, $9,200 (s.
186(1)(b), connected), its 2027 `reassessedTax` (the hand check above missed both). SubCo pays no instalments
after 2026. Run with the rework adding its difference to SubCo's prior tax (before the fix), HoldCo's shares at Alex's
death were worth $286,650, not $280,800 ($290,000 less its $9,200 of Part IV).
