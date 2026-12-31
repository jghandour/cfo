Checked by hand when added (2026-11-30), the value of Alex's shares worked from the law before the engine ran (s.
70(5)(a), (5.3), 88(1)(a)(iii), (c), (d)(i), (ii), (iii), 148(1), (7), (9), 248(1) "cost amount" (f), read in
src/test/resources/law/; the corporate rates as shares-at-death-subsidiary-property-bumped works them).

shares-at-death-subsidiary-property-bumped with Sam, Alex's former common-law partner (as in
shares-at-death-policy-on-former-partner: the union ended March 1, 2026, Sam alive until the end of 2028, with nothing
of his own), and a ten-year term policy OpCo has held on Sam since January 1, 2017: no cash surrender value, an adjusted
cost basis of $20,000. Its coverage ends December 31, 2026, the day of Alex's death, so it's in force immediately before
it and not at the estate's wind-up the day after.

- The value immediately before Alex's death: OpCo winds up into HoldCo under s. 88(1).
  - (B), its property distributed in kind: the policy passes at its cost amount, its $20,000 basis (s. 88(1)(a)(iii)),
    with no income (s. 148(7) gives way). The net cost amount ((d)(i)) is the investments' $40,000 cost and the policy's
    $20,000: $60,000. (d)(iii)'s most bump is HoldCo's $110,000 cost of the shares less $60,000, $50,000, within
    (d)(ii)'s $60,000: $50,000. HoldCo's cost of the investments is $90,000; its wind-up sells them for $100,000, a
    $10,000 gain, $5,000 taxable: Part I 50.1667%, $2,508.33, RDTOH 30⅔%, $1,533.33, CDA $5,000. It distributes the
    policy at its nil value (s. 84(2)), s. 148(7)'s proceeds its basis, no income. It pays out $100,000 − $2,508.33 +
    $1,533.33 = $99,025.00 ($5,000 a capital dividend).
  - (A), OpCo selling: it surrenders the policy for nil (no income, its basis over its cash surrender value) and pays
    HoldCo $94,150.00, as without the policy.
  - (B) pays more: Alex's shares are worth $99,025.00, a $975 loss on their $100,000 cost (`sharesGain` -975,
    `sharesGainOrLoss`), no tax with no other income to take it.
- The final return: the $975 loss, $487.50 allowable, with nothing to take it: a $487.50 net capital loss
  (`netCapitalLosses`), no tax.

Before the fix the value left the policy out (the projection sent only a policy with a value), so the net cost amount
lost its $20,000 basis and the bump was (d)(ii)'s $60,000: the shares $100,000, `sharesGain` nil.
