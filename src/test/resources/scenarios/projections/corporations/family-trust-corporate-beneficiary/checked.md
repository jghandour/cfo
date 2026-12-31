# A family trust pays a corporate beneficiary half of a non-eligible dividend

Worked after the engine ran (the first run of increment 7's payouts, a check of the path end to end), each figure from
the law and matched to the response.

The family trust holds all of OpCo's shares. OpCo starts 2026 with a $30,667 NERDTOH and pays the trust a $90,000
non-eligible dividend on June 30. The trust's allocation is EQUAL between Alex and HoldCo, all of whose shares Alex
holds.

- The trust's payout: $45,000 to each the day it's received (s. 104(24): paid in the year), deducted by the trust (s.
  104(6)(b)), designated non-eligible to each (s. 104(19)): two slips, Alex's and HoldCo's (`recipientId` holdco,
  `beneficiaryCode` CORPORATION). HoldCo's has box 23 $45,000 and boxes 32 and 39 blank, which T4013 fills only "if the
  beneficiary is an individual or a trust" (docs/model/estate-tax.md, Income: the slip's type of beneficiary;
  re-recorded with it); Alex's box 32 $51,750 and box 39 $4,673.08.
- OpCo's dividend refund: the lesser of its NERDTOH, $30,667, and 38 1/3% of $90,000, $34,500 (s. 129(1)(a)): $30,667.
- HoldCo: a taxable dividend of $45,000 received from OpCo on its share (s. 104(19)); line 320, $45,000 deducted (s.
  112(1)), so taxable income nil. Connected: HoldCo is beneficially interested in the trust (s. 248(25)(a)), so they
  don't deal at arm's length (s. 251(1)(b)); the trust's 100% of OpCo's voting shares belong to a person HoldCo doesn't
  deal at arm's length with, so OpCo is controlled by HoldCo (s. 186(2)) and connected with it (s. 186(4)(a)). Part IV
  (s. 186(1)(b)): $30,667 × $45,000 ÷ $90,000 = $15,333.50, $15,334 on Schedule 3's whole dollars (B30). Response:
  `partIVTax` 15334, `taxableDividendsDeductible` 45000, `netIncome` 45000; its year's `dividendsReceived` $45,000
  non-eligible, Schedule 3's row (re-recorded when the report took them in).
- HoldCo's cash: the $45,000 into its cash-flow account on June 30; its Part IV owed at the year end ($15,334), net
  assets $29,666.
