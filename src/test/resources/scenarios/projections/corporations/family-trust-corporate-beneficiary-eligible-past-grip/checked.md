# A family trust pays a corporate beneficiary part of an eligible dividend past the payer's GRIP

Checked by hand on 2026-12-04, before the engine ran, from ITA s. 89(1) "excessive eligible dividend designation" and
"general rate income pool" (E(a)), 104(19), 112(1), 129(1)(a), 185.1(2), 186(1)(b) and 186(4)(a),
src/test/resources/law/ (docs/model/corporate-tax.md, Conventions).

The family trust holds all of OpCo's shares. OpCo starts 2026 with a $20,000 GRIP and no refundable tax, earns nothing,
and pays the trust a $60,000 eligible dividend on July 1. The trust's allocation is EQUAL between Alex and HoldCo, all
of whose shares Alex holds.

- OpCo: A, the eligible dividends paid, $60,000; B, its GRIP at the year's end, $20,000; an excessive eligible dividend
  designation of $40,000, which it elects under s. 185.1(2), no Part III.1 tax: two thirds of the dividend a separate
  taxable dividend other than an eligible one ((b)), received by the trust ((c)): $20,000 eligible and $40,000
  non-eligible. No RDTOH, so no dividend refund.
- The trust pays each beneficiary half of each type that day: $10,000 eligible and $20,000 non-eligible, deducted and
  designated by type (s. 104(19)): both slips box 49 $10,000 and box 23 $20,000; HoldCo's gross-up and credit boxes
  blank (box 18 a corporation).
- HoldCo: taxable dividends of $30,000 on OpCo's share, line 320 $30,000 (s. 112(1)), taxable income nil; connected
  through the trust (s. 186(2), (4)(a)), Part IV its share of OpCo's nil refund (s. 186(1)(b)): nil. Its GRIP at the
  year's end $10,000 (E(a): the eligible dividend received). Its `dividendsReceived` $10,000 eligible and $20,000
  non-eligible.

The engine then ran and agreed with every figure above.
