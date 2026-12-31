Checked by hand when added (2026-12-08), worked from the request before the engine ran, from ITA s. 3, s. 70(5), s.
111(1)(a), (8), s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)(A), s. 118.1(3), (4.1)(a), (5), (5.1), ss.
82(1)(b), 84(2), 121, 152(6)(c), 164(6) and the Taxation Act, 2007 ss. 9(21), 19.1(a.4).

`gifts-by-will-final-return-loss-with-shares`'s Alex ($100,000 salary in 2026 and 2027, $118,873 carrying-charge
interest on June 30, 2027 creating a $20,000 non-capital loss, $60,000 `charitableGiftsByWill`), with HoldCo holding
$40,000 of cash and no CDA. What this scenario pins is the convention's stated cost (docs/model/estates.md, Conventions,
Gifts before the shares): a way (`DOUBLE_TAX`) that absorbs the entire final-return loss leaves the year before room
that the gifts, sized on the loss before the shares, did not take.

- **The gifts before the shares**: identical to `gifts-by-will-final-return-loss-with-shares`: 2026's claim is sized
  with the $20,000 non-capital loss taken first (not booked), claiming $31,185.30 of the will's gifts (refund
  $12,507.59), leaving $4,100.00 of 2026 federal tax uncovered and $28,814.70 of will gifts left.
- **The shares**: HoldCo's gain at death is $40,000 ($20,000 taxable capital gain); the wind-up's s. 84(2) non-eligible
  dividend is $40,000 ($46,000 grossed up).
  - Under `DOUBLE_TAX`: the $20,000 taxable capital gain is met in full by the $20,000 non-capital loss (final return
    net income nil, tax nil). On the T3 ($46,000 grossed-up non-eligible dividend), the remaining will gifts cover all
    federal and Ontario tax (`taxOnShares` nil).
  - Under `LOSS_CARRY_BACK`: s. 164(6) eliminates the $40,000 gain (final return tax nil, same T3 dividend and nil tax).
  - `DOUBLE_TAX` and `LOSS_CARRY_BACK` tie at nil `taxOnShares`, and the policy's tie-breaker (fewest elections) picks
    `DOUBLE_TAX`.
- **After the shares**: `DOUBLE_TAX`'s $20,000 taxable capital gain absorbed the entire $20,000 non-capital loss on the
  final return, leaving $0 of loss to carry back to 2026 (`lossCarryBacks` empty). Before the lost-gifts raise, 2026's
  claim stayed at $31,185.30, leaving $4,100.00 of 2026 federal tax uncovered while the T3 claimed $12,737.59 and left
  $16,077.11 carried forward and lost.
