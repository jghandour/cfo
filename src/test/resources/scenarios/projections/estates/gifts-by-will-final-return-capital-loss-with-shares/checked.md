Checked by hand when added (2026-12-08), worked from the request before the engine ran, from ITA s. 3(b), s. 70(5), s.
111(2)(a), s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)(A), s. 118.1(3), (4.1)(a), (5), (5.1), ss. 82(1)(b),
83(2), 84(2), 112(3.2), 121, 152(6)(c), 164(6) and the Taxation Act, 2007 ss. 9(21), 19.1(a.4).

`gifts-by-will-final-return-loss-with-shares`'s Alex ($100,000 salary in 2026 only, dying December 31, 2027, $60,000
`charitableGiftsByWill`, HoldCo with $120,000 cash and $70,000 CDA), with a final-return net capital loss instead of a
non-capital loss: no 2027 salary and a non-registered account worth $20,000 with a $60,000 adjusted cost base. At death
(s. 70(5)), the account's deemed disposition realizes a $40,000 capital loss ($20,000 allowable capital loss / net
capital loss).

- **2026 as filed**: identical to `gifts-by-will-final-return-loss-with-shares` ($98,873 taxable income, $13,113.74
  federal, $5,946.96 Ontario + $25.79 surtax + $750 premium = $19,836.49).
- **The final return without the shares (2027)**: net income nil, net capital loss $20,000 (s. 111(8)); no tax, claims
  none of the will's gifts.
- **The gifts before the shares**: under s. 111(2)(a), a final-return net capital loss may be deducted against any
  income of the preceding year. Sized with the $20,000 net capital loss carried back to 2026 first (not booked), 2026
  taxable income is $78,873 and federal tax is $9,013.74, so 2026 claims $31,185.30 of the will's gifts (credit
  $9,013.74 federal, $3,468.06 Ontario; refund $12,507.59), leaving $28,814.70 of gifts.
- **The shares**: as in `gifts-by-will-final-return-loss-with-shares`, `LOSS_CARRY_BACK` leaves $10,000 of capital gain
  ($5,000 taxable capital gain) on the final return, which is absorbed inside s. 3(b) by the $20,000 allowable capital
  loss (`taxOnShares` nil; T3 claims $17,220.57 of the remaining gifts, T3 tax nil).
- **The loss after the shares**: s. 3(b) leaves $20,000 − $5,000 = $15,000 of net capital loss, carried back to 2026
  under s. 111(2)(a) (`lossCarryBacks.p1` `netCapitalLosses` 2026 $15,000), saving 20.5% + 9.15% = $4,447.50, and
  leaving $1,025.00 of 2026 federal tax and $1,106.40 of Ontario basic tax uncovered.
