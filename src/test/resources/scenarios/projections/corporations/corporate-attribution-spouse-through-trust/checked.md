# The corporate attribution rule with the spouse's shares in a family trust

corporate-attribution-spouse with Sam's 10 preferred shares held by a family trust (an inter vivos trust created
November 1, 2025, its only beneficiary Sam, discretionary; EQUAL) and the $5,000 eligible dividend of July 1, 2026 paid
on them to the trust, which pays it to Sam the same day. Worked from the law by comparison with
corporate-attribution-spouse after the engine ran (2026-11-11): ITA s. 74.4(2), s. 248(1) "specified shareholder" (e),
s. 104(19), s. 120.4(1), read in src/test/resources/law/.

- s. 74.4(2)(a): Sam, Alex's spouse (a designated person), is deemed by (e) to own every share the trust owns (her share
  of its income and capital is at the trustees' discretion): all 10 preferred shares, 10% or more of the class, so a
  specified shareholder as before. The trust's terms don't bar her (s. 74.4(4) doesn't apply).
- (g): the $5,000 the trust pays Sam is designated under s. 104(19), "deemed to be a taxable dividend on the share
  received by" her, so a taxable dividend she received; it's split income ("split income" (a)(i): she isn't active,
  Alex, active, makes HoldCo's business a related business, and her interest derives its value from the trust's shares,
  (c)(i)(B)). So $6,900 grossed up comes off, as when she held the shares: 2026 deemed interest $30,000 - $13,800 -
  $6,900 = $9,300; 2027 $16,200.
- The returns: 2026 Alex $186, Sam's split income tax $1,967.21, both corporate-attribution-spouse's. The trust's T3
  2026: $5,000 received and paid out, no tax.
- At the deaths in 2027 the preferred shares are the trust's, not Sam's: no $10 gain on her final return (taxable
  capital gain $5 there), so her net income is $5 lower; Alex's spouse amount is 14% x $5 = $0.70 more, his 2027 tax
  $18,774.90 (was $18,775.60).

The engine agreed with every figure above.

Reworked from the law 2026-11-11 (an independent review of slice 5), not from the engine: (d) $1,000,000 x 3% x
365/365 = $30,000; (f) $10,000 x 1.38 = $13,800; (g) the trust's $5,000, designated under s. 104(19) and so a taxable
dividend Sam received, in her split income (she isn't active; Alex, active, makes it a related business through her
interest, (c)(i)(B)): $6,900; $30,000 - $13,800 - $6,900 = $9,300. 2027: $30,000 - $13,800 = $16,200. The 2026 returns
are corporate-attribution-spouse's, hand-checked there (the same amounts on the same lines). 2027: Sam's final return
without the preferred shares' $10 gain (the trust's, not hers: s. 70(5) reaches property she owns), $5 less net income,
and Alex's spouse amount 14% x $5 = $0.70 more (federal; Ontario's not reworked here). Every other figure above agrees.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $10.00 (the trust's part of the wind-up payout), toHeirs $155,905.28 up by it; no other figure
moves.
