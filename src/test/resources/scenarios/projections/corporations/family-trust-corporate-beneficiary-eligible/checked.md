# A family trust pays a corporate beneficiary half of an eligible dividend

Checked by hand on 2026-12-04, before the engine ran, from ITA s. 89(1) "eligible dividend" and "general rate income
pool" (E(a)), 104(19), 112(1), 129(1)(a), 129(4) "eligible refundable dividend tax on hand", 186(1)(b), 186(2),
186(4)(a), 248(25)(a) and 251(1)(b), src/test/resources/law/ (docs/model/corporate-tax.md, Intercorporate dividends,
Part IV, safe income, and elections (Schedules 3, 53, 55, 89, T2054): dividends designated by a trust).

The family trust holds all of OpCo's shares. OpCo starts 2026 with a $100,000 GRIP and a $10,000 ERDTOH and pays the
trust a $60,000 eligible dividend on June 30. The trust's allocation is EQUAL between Alex and HoldCo, all of whose
shares Alex holds.

- The trust pays $30,000 to each that day, deducted (s. 104(6)(b)) and designated eligible to each (s. 104(19)): box 49
  $30,000 on both slips; Alex's box 50 $41,400, HoldCo's boxes 50 and 51 blank (box 18 a corporation, T4013).
- OpCo's dividend refund: the lesser of 38 1/3% of its $60,000 eligible dividends, $23,000, and its ERDTOH, $10,000 (s.
  129(1)(a)(i)): $10,000. Its GRIP covers the dividend, no Part III.1 tax.
- HoldCo receives a $30,000 taxable dividend on OpCo's share (s. 104(19)), an eligible dividend in its hands (s. 89(1)
  "eligible dividend" (a): paid and designated by OpCo): line 320 $30,000 (s. 112(1)), taxable income nil. Connected:
  HoldCo is beneficially interested in the trust (s. 248(25)(a)), so they don't deal at arm's length (s. 251(1)(b)) and
  the trust's 100% of OpCo's voting shares makes OpCo controlled by HoldCo (s. 186(2), (4)(a)). Part IV (s. 186(1)(b)):
  $10,000 × $30,000 ÷ $60,000 = $5,000, all of it on eligible dividends from a payer whose refund came from its ERDTOH:
  HoldCo's ERDTOH at the year's end $5,000 (s. 129(4)). Its GRIP at the year's end $30,000 (E(a): the eligible dividend
  received). Its `dividendsReceived` $30,000 eligible.
- HoldCo's cash: $30,000 into its cash-flow account on June 30; the $5,000 Part IV owed at the year's end.

The engine then ran and agreed with every figure above.
