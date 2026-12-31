Checked by hand (2026-11-15), a holding corporation with non-capital losses wound up at a last death: Alex, 60, single,
retired, holds all of HoldCo (100 common shares, paid-up capital $100, his cost nil) and dies December 31, 2026; the
estate winds HoldCo up the day after (the default, docs/model/shares-at-death.md). HoldCo holds a fund worth $300,000
costing $100,000, nothing growing, an empty chequing account, and $100,000 of non-capital losses carried forward from
before the plan (`opening.nonCapitalLosses`, undated: taken as last year's). Its GRIP, CDA and RDTOH open at nil. The
corporation's figures and the shares' value were worked out from the law before the engine ran.

- 2026: no income, no expense, no dividend: its return has nil taxable income and tax, and its $100,000 of losses carry
  forward to 2027 (s. 111(1)(a): 20 years).
- The wind-up's year, from HoldCo's December 31 figures: the fund is sold at its value, a $200,000 capital gain,
  $100,000 taxable (s. 38(a)), its net income. The non-capital losses come off it (s. 111(1)(a)): the estate's
  acquisition of Alex's shares is deemed not an acquisition of control (s. 256(7)(a)(i)(C), for the purposes of s.
  251.2(2)(a)), so it is no loss restriction event and s. 111(5) doesn't wipe them. Taxable income nil: no Part I tax
  (federal, s. 123, 124), no refundable tax (s. 123.3), no Ontario tax, and nothing added to the non-eligible RDTOH (s.
  129(4) "non-eligible refundable dividend tax on hand" (a): 30 2/3% of the lesser of its aggregate investment income
  and its taxable income, nil), so no dividend refund. The CDA gains the gain's untaxed half, $100,000 (s. 89(1)
  "capital dividend account" (a)).
- The payout, $300,000 (no tax): the paid-up capital, $100, and $299,900 deemed a dividend (s. 84(2)), of which $100,000
  is a capital dividend (s. 83(2), its CDA) and $199,900 a taxable dividend, non-eligible (no GRIP, s. 89(1)).
- Alex's shares are worth that immediately before his death (s. 70(5)(a), the wind-up's payout): $300,000, all gain over
  a nil cost, the estate's cost (s. 70(5)(b)).
- Before the wind-up opened with the year's next opening, it left the losses out: taxable income $100,000, Part I
  federal 28% $28,000.00, refundable 10 2/3% $10,666.67, Ontario 11.5% $11,500.00, $50,166.67; RDTOH 30 2/3% $30,666.67,
  all refunded on the wind-up's dividend (38 1/3% of it is far more, s. 129(1)(a)); net $19,500.00, so a payout of
  $280,500.00 with $180,400.00 non-eligible. The losses give the estate $19,500.00 more.

Worked after the engine ran (the shares at death and estate income tax calculators', each checked by its own model): the
way taken, the final return's and the estate's tax on it, and the after-tax estate.
