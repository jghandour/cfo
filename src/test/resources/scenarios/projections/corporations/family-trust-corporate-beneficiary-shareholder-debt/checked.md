# A shareholder loan to a person connected with the trust through its corporate beneficiary

Worked from the law before the engine ran (2026-12-04): ITA s. 15(2), (2.6), s. 80.4(2), (8), s. 251(1)(b), (2)(b), s.
248(25)(a), read in src/test/resources/law/; the prescribed rate 3% throughout (Reg. 4301(c);
`tax/prescribed-rates.json`).

The family trust (created January 1, 2026) holds all of OpCo's shares; its one beneficiary is HoldCo, all of whose
shares Alex holds. Alex is no beneficiary and holds no OpCo shares. OpCo lends Alex $20,000 on April 1, 2026, interest
free, from its $30,000 of cash; he repays it on June 30, 2027. Alex dies December 31, 2027.

- Connected with a shareholder: the trust is OpCo's shareholder. Alex controls HoldCo, so they're related (s.
  251(2)(b)(i)) and don't deal at arm's length (s. 251(1)(a)); HoldCo is beneficially interested in the trust (s.
  248(25)(a)), so the trust and Alex don't deal at arm's length (s. 251(1)(b): "any person not dealing at arm's length
  with the taxpayer would be beneficially interested in the trust"). The loan is to a person not dealing at arm's length
  with a shareholder (s. 15(2)(a)(ii) and s. 80.4(2), (8)).
- s. 15(2): repaid June 30, 2027, before its window closes (December 31, 2027, a year after OpCo's 2026 year end, s.
  15(2.6)): no inclusion.
- s. 80.4(2): interest at the prescribed rate on the amount owed, none paid: 2026, April 1 to December 31, 275 days:
  $20,000 x 3% x 275/365 = $452.05; 2027, January 1 to June 29, 180 days: $20,000 x 3% x 180/365 = $295.89; each other
  income on December 31. Alex's tax on either: nil (under the basic personal amounts).
- Before increment 8 the engine read only the trust's person beneficiaries: Alex was unconnected, the loan bore no
  benefit.
- OpCo: $30,000 - $20,000 = $10,000 of cash at the end of 2026, $20,000 owed to it; $30,000 at the end of 2027.

The engine agreed with every figure above.
