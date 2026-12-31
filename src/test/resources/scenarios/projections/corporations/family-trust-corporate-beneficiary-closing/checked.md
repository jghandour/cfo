# A family trust pays a corporate beneficiary that closes before the trust's year ends

Checked by hand on 2026-12-04, before the engine ran, from ITA s. 82(1)(b), 104(6)(b), 104(13)(a), 104(19), 104(24),
121, 129(1) and T4013 (boxes 18, 23, 26), src/test/resources/law/ and src/test/resources/forms/; the reading is
docs/model/trusts.md's, Decisions, 6 (the closing year as the law reads).

The family trust holds all of OpCo's shares. OpCo starts 2026 with a $30,667 NERDTOH and pays the trust a $90,000
non-eligible dividend on April 30. The trust's allocation is EQUAL between Alex and HoldCo, all of whose shares Alex
holds. HoldCo closes on June 30, 2026.

- The trust's payout: $45,000 to each on April 30, the day it's received (s. 104(24): paid in the year); HoldCo exists
  that day, so it's payable. The trust deducts both, $90,000 (s. 104(6)(b) A: "became payable in the year to ... a
  beneficiary").
- HoldCo's last taxation year ends June 30, before the trust's ends on December 31: it has no taxation year "in which
  the particular taxation year ends", so s. 104(13)(a) includes none of its $45,000 in its income and s. 104(19) can't
  designate it ((a)(ii) needs an amount included in its income). HoldCo's return: no Schedule 3 row, line 320 nil, Part
  IV nil, `dividendsReceived` nil; the $45,000 is cash into its cash-flow account on April 30, no one's income.
- The trust's T3: Alex's $45,000 designated non-eligible (box 23 $45,000, box 32 $51,750, box 39 $4,673.08); HoldCo's
  slip (box 18 a corporation) box 23 nil, box 26 $45,000, all of it dividends not designated. HoldCo's part stays the
  trust's dividend for s. 82(1)(b): its gross-up 15% × $45,000 = $6,750 is the trust's net and taxable income ($90,000
  of dividends and the gross-up less the $90,000 deducted). Federal tax 33% × $6,750 = $2,227.50 less the dividend tax
  credit 9.0301% × $51,750 = $4,673.08 (s. 121): nil; Ontario 20.53% × $6,750 = $1,385.78 less 2.9863% × $51,750 =
  $1,545.41: nil. The trust pays no tax.
- OpCo's dividend refund: the lesser of its NERDTOH, $30,667, and 38 1/3% of $90,000, $34,500 (s. 129(1)(a)): $30,667,
  as without the closing.
- Alex: the trust's $45,000 non-eligible (designated); HoldCo's $45,000 reaches Alex at its closing as a s. 84(2)
  dividend on his shares (no CDA, no GRIP, no paid-up capital: non-eligible).

The engine then ran and agreed with every figure above (after a fix to the association request: its first run was
refused, the association request naming HoldCo after its closing).
