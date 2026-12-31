Checked by hand when added (2026-12-07), worked from the law before the engine ran: earlier-estate-shares-redeemed with
a $100,000 term policy on Alex's life, Sam Designs' and payable to it (no premium, adjusted cost basis nil), the insurer
paying the claim on the day of the death (`claimPaidDaysAfterDeath` 0).

Alex dies on December 31, 2026, his estate, leaving the household, holding all of Alex Consulting and 30 of Sam Designs'
100 common shares (cost and paid-up capital nil). On January 1, 2027 the estate winds Alex Consulting up and Sam Designs
redeems the estate's 30 shares (s. 84(3)), as in earlier-estate-shares-redeemed. Its 2026 year is that scenario's (the
corporate tax calculator's, not checked here): net assets of $213,358 and a general rate income pool of $36,000 before
the claim, nothing paid in 2026.

- The claim: received on December 31, 2026, in Sam Designs' 2026 year; not income. Its capital dividend account is the
  proceeds less the policy's adjusted cost basis, $100,000 (s. 89(1) "capital dividend account" (d)). Its 2026 close:
  net assets $313,358, CDA $100,000, GRIP $36,000 (the claim isn't income, so the pool doesn't move).
- The shares' value immediately before the death (s. 70(5)(a)): the policy at its cash surrender value, nil for a term
  policy (s. 70(5.3)), so $64,007.40, 30% of $213,358, as without it: Alex's gain on them $64,007.40.
- The price: the holding's part of Sam Designs' route-free winding-up on the day, its 2026 close, the claim in its cash
  (Reading 11; Conventions, The price): 30% of $313,358 = $94,007.40, all a deemed dividend (s. 84(3)(a): no paid-up
  capital).
- The s. 83(2) election, its two candidates (the policy's `redemptionCapitalDividend`, `MOST_TO_ESTATE`):
  - Elected on the full $94,007.40 (T2054 line 100): a capital dividend of all of it, within the $100,000 account (s.
    83(2)(a)), no taxable part. The estate's proceeds nil (s. 54 "proceeds of disposition" (j)), its cost $64,007.40 (s.
    70(5)(b)): a loss of $64,007.40 before s. 112(3.2). The stop-loss rule, (a): the lesser of (i) the capital dividend,
    $94,007.40, and (ii) the loss less the taxable dividends, $64,007.40 − $0, so $64,007.40, past (iii) half the lesser
    of the loss and the gain at death, ½ × $64,007.40 = $32,003.70, by $32,003.70: the loss $32,003.70.
  - Not elected: $94,007.40 taxable, $36,000 designated eligible (the room, s. 89(14)) and $58,007.40 non-eligible; no
    reduction ((i) nil), the loss $64,007.40.
  - Elected leaves the estate more: its dividend tax-free in place of $94,007.40 of taxable dividends on its T3 on top
    of Alex Consulting's wind-up, at the cost of $32,003.70 less loss to carry back (half of it a taxable gain on the
    final return): elected.
- Not affiliated, as in earlier-estate-shares-redeemed (the estate's beneficiaries outside the plan, s. 251.1(1)(g)): s.
  40(3.6) doesn't reach the loss.
- `LOSS_CARRY_BACK` carries both estate losses back (s. 164(6)): Alex Consulting's $264,913 and the redemption's
  $32,003.70, $296,916.70 against the final return's gain of $264,913 + $64,007.40 = $328,920.40: the net gain
  $32,003.70, $16,001.85 taxable.
- Sam Designs' 2027: the price paid from its cash on January 1, a capital dividend of $94,007.40 (its CDA left
  $5,992.60), no taxable dividend; Sam its only holder from that day.

The engine agreed on every figure above. Worked after it ran: the estate's tax on the shares, $87,049.74 (the estate
income tax calculator's, on Alex Consulting's wind-up dividends alone), the final return's tax on them nil (its
$16,001.85 taxable within the credits), the after-tax estate $264,913 + $94,007.40 − $87,049.74 = $271,870.66.
