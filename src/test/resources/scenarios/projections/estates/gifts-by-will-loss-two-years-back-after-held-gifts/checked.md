Checked by hand when added (2026-12-08), worked from the request before the engine ran, from ITA s. 3, s. 70(5), s.
111(1)(a), (8), s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)(A), s. 118.1(3), (4.1)(a), (5), (5.1), ss.
82(1)(b), 83(2), 84(2), 112(3.2), 121, 152(6)(c), 164(6) and the Taxation Act, 2007 ss. 9(21), 19.1(a.4), 48.

Three-year plan (2026–2028) for `gifts-by-will-final-return-loss-with-shares`'s Alex (dying December 31, 2028, $60,000
`charitableGiftsByWill`, HoldCo $120,000 cash and $70,000 CDA, $118,873 carrying-charge interest on June 30, 2028 giving
a $20,000 non-capital loss): $105,000 salary in 2026, $110,000 in 2027, $100,000 in 2028. What this scenario pins is the
after-run loss decision sending the remaining loss two years back (to 2026) because the year before's (2027's) held gift
claim lowered what a dollar of loss is worth in 2027 (docs/model/estates.md, Conventions, Gifts before the shares).

- **Before gifts**: both 2026 ($105,000) and 2027 ($110,000) sit in the 20.5% federal + 9.15% Ontario bracket with
  Ontario basic tax above the 20% Ontario surtax threshold (Taxation Act, 2007 s. 48: $5,818 in 2026 and 2027 at 0%
  inflation), making the top dollars worth 20.5% + 9.15% × 1.20 = 31.48%. Because 2027 has more income inside the 20%
  surtax band than 2026, without a gift claim in 2027 the $20,000 loss would favour 2027 over 2026.
- **The gifts before the shares**: sized with the $20,000 non-capital loss carried back first (not booked), 2027 claims
  the will's gifts up to its remaining federal tax, and the Ontario gift credit (11.16% past $200) drops 2027's Ontario
  basic tax well below the $5,818 surtax threshold, eliminating 2027's Ontario surtax completely.
- **The shares**: as in `gifts-by-will-final-return-loss-with-shares`, `LOSS_CARRY_BACK` leaves $5,000 of taxable
  capital gain on the final return, reducing the 2028 non-capital loss to $15,000.
- **The loss after the shares**: with 2027's gift claim held as booked, a dollar of loss in 2027 saves only 20.5% +
  9.15% = 29.65% (no Ontario surtax left), while in 2026 (no gift claim) the top dollars still save 20.5% + 9.15% ×
  1.20 = 31.48% (20% Ontario surtax active). `MOST_TAX_A_DOLLAR_FIRST` therefore carries the $15,000 non-capital loss
  two years back into 2026 (`lossCarryBacks.p1` `nonCapitalLosses` 2026 $15,000).
