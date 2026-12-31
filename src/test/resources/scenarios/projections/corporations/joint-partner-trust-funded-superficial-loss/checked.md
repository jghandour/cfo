# A loss made superficial by the spouse's joint partner trust

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2028) and Sam
(born January 1, 1956, dies December 31, 2028), spouses since 2000. No returns, inflation nil, Ontario. Alex holds a
fund account worth $100,000 at a $50,000 cost, realizing $20,000 of gain on purpose at the end of 2026, and a broker
account of XEQT worth $40,000 at a $60,000 cost; loss harvesting is on. Sam holds $50,000 of XEQT at its $50,000 cost.
On January 10, 2027 Sam (71) creates a joint spousal or common-law partner trust, Sam and Alex its income beneficiaries,
Sam alone its capital beneficiary, and gives it the account's holdings. ITA s. 40(1), (2)(g)(i), 53(1)(f), 54
"superficial loss", 73(1), (1.01)(c)(iii), (1.02), 70(5), 104(4)(a)(iii), 251.1(1)(a), (g), (3), read in
src/test/resources/law/.

## 2026

- December 31: the $20,000 gain on purpose (the fund's cost $50,000 → $70,000). The harvest sells XEQT as far as its
  loss offsets the year's gains: all of it, $40,000 at its $60,000 cost, a $20,000 loss, switched into a similar fund (a
  different property) at $40,000.

## The trust (January 10, 2027)

- s. 73(1.01)(c)(iii), (1.02)(b): Sam's holdings go at their cost, $50,000, no gain or loss on Sam's return; the trust's
  cost $50,000. The trust acquires $50,000 of XEQT, the property Alex sold, 10 days after the sale.
- s. 251.1(1)(g)(i): Alex is a majority-interest beneficiary of the trust ((3)(a): his income interest with that of Sam,
  his spouse, affiliated with him by (1)(a), is all of its income), so the trust is affiliated with Alex.
- s. 54 "superficial loss" (a), (b): in the period from December 1, 2026 to January 30, 2027 the trust acquires $50,000
  of the property and still owns it at its end, more than the $40,000 Alex sold: the whole loss is superficial, nil (s.
  40(2)(g)(i)). Alex's 2026 return, reworked: the $20,000 gain stands alone, $10,000 taxable (sharesGainOrLoss 20,000),
  within his basic personal amount: no tax.
- s. 53(1)(f): the $20,000 is added to the cost of the trust's XEQT: $70,000 (the plan adds it from the year after the
  loss's, as the holdings arrive).

## The deaths (December 31, 2028)

- Alex's final return (s. 70(5)): the fund, $100,000 − $70,000, a $30,000 gain; the switched fund $40,000 at $40,000,
  none: $15,000 taxable.
- The trust, at the later death (s. 104(4)(a)(iii); both on the same day): its XEQT deemed disposed of at $50,000, its
  cost $70,000, a $20,000 capital loss; $10,000 allowable, the year's net capital loss (T3 netCapitalLoss).
- Without the trust in the loss rules, Alex's 2026 would have netted nil and the trust's disposition nothing.

The engine agreed with every figure above, once it added the cost to a holding that arrives in the year (its first run
had added it at the year's start, before the trust held anything). A first version of the plan, Alex transferring his
own XEQT to his alter ego trust, was dropped before checking: s. 47(1) pools his identical units across his accounts, so
the harvest sold those units too and the trust received the switched fund.
