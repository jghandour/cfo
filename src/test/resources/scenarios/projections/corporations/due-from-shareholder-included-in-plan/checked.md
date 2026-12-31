Checked by hand (2026-11-12), before the engine ran: an advance lent during the plan and not repaid by its window's
close, so income for a year of the plan (DUE_FROM_SHAREHOLDER). HoldCo lends Alex $20,000 on April 1, 2026, from its
cash ($30,000 at the start) into his chequing account. He repays $5,000 on June 30, 2027 and $15,000 on March 31, 2029.
The prescribed rate is 3% throughout (Reg. 4301(c); `tax/prescribed-rates.json`, its last quarter held after). Alex
lives to the end of 2029. The rest of the plan is due-from-shareholder-lent-in-plan's.

- The 2026 advance's window closes December 31, 2027, a year after HoldCo's 2026 year end (ITA s. 15(2.6)). By then
  $5,000 is repaid, so $15,000 is still owed: included in Alex's income for 2026, the year it was lent (s. 15(2)), on
  the T1's line 13000 (other income; the T1 has no line of its own for it). The plan knows the repayments when the 2026
  return is filed, so it's filed with them (CRA Folio S3-F1-C2 para. 2.34): nothing is reassessed.
- A repayment before the close is never of the included part: the $5,000 repays the part that isn't income. The included
  $15,000 bears no benefit (s. 80.4(3)(b)).
- The interest benefit (s. 80.4(2)) on the $5,000 not included, from the day lent (owed at its end) to the day before
  its repayment: 2026, April 1 to December 31, 275 days: $5,000 × 3% × 275/365 = $113.01; 2027, January 1 to June 29,
  180 days: $5,000 × 3% × 180/365 = $73.97; each other income on December 31.
- 2026: other income $15,000 + $113.01 = $15,113.01 beyond the plan's other income; total income $50,000 (the RRSP
  withdrawal) + $15,113.01 = $65,113.01.
- 2027: total income $73.97, the benefit alone. 2028: nothing owed but the included part, no benefit, total income nil.
- 2029: the $15,000 repaid March 31 repays the included part: deducted (s. 20(1)(j)), `shareholderLoanDeduction`
  $15,000; total income $50,000 (the RRSP at his death), net income $35,000.
- HoldCo: $30,000 − $20,000 = $10,000 of cash at the end of 2026, $20,000 owed to it (`lentToShareholders` $20,000);
  2027: + $5,000 = $15,000, $15,000 owed (`repaidByShareholders` $5,000); 2028 the same; 2029: + $15,000 = $30,000,
  nothing owed (`repaidByShareholders` $15,000).

The engine's figures, run after, match every figure above. A first run repaid the $15,000 in 2028, a year with no other
income, so the deduction made a $15,000 non-capital loss. The engine carried it back to 2026, the year of the inclusion
(lossCarryBacks.nonCapitalLosses 2026, a refund of $3,745.96 on 2026's taxable income less $15,000), which s. 111(1)(a)
allows (a year's non-capital losses "for the ... 3 taxation years immediately following the year": 2028 is one of
2026's), so it rightly didn't reduce 2029's. The repayment moved to 2029 to keep the check on the deduction, and the
2029 RRSP figure ($50,000, what's left of it at his death) was read from that run.
