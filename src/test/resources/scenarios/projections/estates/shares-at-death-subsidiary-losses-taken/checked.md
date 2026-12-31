Checked by hand (2026-11-15), a subsidiary's losses wound up into its parent in the year of a last death, worked from
the law before the engine ran (s. 88(1.1), (1.2), s. 111(1), s. 256(7)(a), read in src/test/resources/law/): Alex, 60,
single, retired, holds all of HoldCo (100 common shares, paid-up capital $100, his cost nil) and dies December 31, 2026;
the estate winds HoldCo up the day after (the default, docs/model/shares-at-death.md). HoldCo holds a fund worth
$300,000 costing $100,000, nothing growing, an empty chequing account, and no losses of its own. OpCo, all of whose
shares HoldCo holds, has nothing but $100,000 of non-capital losses carried forward from before the plan
(`opening.nonCapitalLosses`) and is wound up into HoldCo under s. 88(1) on June 30, 2026, paying it nothing.

- OpCo's losses become HoldCo's (s. 88(1.1): HoldCo held all its shares immediately before the winding-up, at least 90%
  of each class, the subsection's opening words; not deducted by OpCo, (a); deductible by it in a year after the
  winding-up began, (b); deemed HoldCo's, (c) for a loss from OpCo's business, (d) from another source, either way the
  same here), for HoldCo's taxation years beginning after the winding-up began: not its 2026 year (begun January 1), but
  its wind-up's year, begun the day after Alex's death. The estate's acquisition of HoldCo's shares is deemed no
  acquisition of control for s. 88(1.1) (s. 256(7)(a)(i)(C)), so (e) doesn't reach them.
- HoldCo's 2026: no income, no tax; it closes the year with OpCo's $100,000 of non-capital losses.
- The wind-up's year: the fund sold at its value, a $200,000 capital gain, $100,000 taxable (s. 38(a)), its net income;
  the $100,000 of losses come off it (s. 111(1)(a)), taxable income nil: no Part I, refundable or Ontario tax, nothing
  added to the non-eligible RDTOH, no dividend refund. The CDA gains the gain's untaxed half, $100,000.
- The payout, $300,000: the paid-up capital, $100, and $299,900 deemed a dividend (s. 84(2)), $100,000 of it a capital
  dividend (s. 83(2)) and $199,900 non-eligible. Alex's shares are worth that immediately before his death (s.
  70(5)(a)).
- The same figures as shares-at-death-holdco-non-capital-losses, where the losses are HoldCo's own. Before the wind-up's
  opening had the losses HoldCo took (the stored opening was the row's as it closed, before OpCo's losses came), the
  wind-up was taxed on $100,000: $50,166.67 of Part I less a $30,666.67 refund, $19,500.00, a $280,500.00 payout.

Worked after the engine ran (the shares at death and estate income tax calculators', each checked by its own model): the
way taken, the final return's and the estate's tax on it, and the after-tax estate.
