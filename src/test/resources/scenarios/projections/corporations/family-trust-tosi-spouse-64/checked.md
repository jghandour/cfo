# A family trust's payouts: the spouse of a beneficiary 64 or older is free of TOSI

Worked from the law before the engine ran (2026-11-11). family-trust-tosi with Alex born January 1, 1961 (65 in 2026;
dies in 2027): Alex (active in OpCo's business, `activeIn`) and Sam, Alex's spouse (born 1972, not active in it), are
the beneficiaries of the family trust, which holds all of OpCo's common shares; neither holds a share directly. OpCo
carries on a business (its $100,000 business income) and pays the trust a $120,000 non-eligible dividend on December 31,
2026; EQUAL pays Alex and Sam $60,000 each the same day. Neither has other income (no OAS or CPP asked). Ontario.

## TOSI (s. 120.4(1))

Each payout is designated under s. 104(19), so it's "deemed to be a taxable dividend on the share received by a
taxpayer": "split income" (a)(i), a taxable dividend received in respect of shares of a private corporation, unless an
excluded amount ((c) leaves out what (a) includes, (c)(i)).
- Alex: OpCo's business is an excluded business of Alex's ("excluded amount" (e)(ii)): free of TOSI, as in
  family-trust-tosi.
- Sam: OpCo's business is a related business in respect of Sam (Alex active in it, (a)(ii) of "related business"), not
  Sam's excluded business, no excluded shares (the share it's deemed received on is the trust's, not one Sam owns,
  (g)(i)), no reasonable return given. But s. 120.4(1.1)(c)(i): the amount would be an excluded amount in respect of
  Sam's spouse Alex if included in Alex's income ((A): OpCo's business is Alex's excluded business), and Alex attained
  64 before 2026 ((B): 64 on January 1, 2025). So it's deemed an excluded amount: free of TOSI, no warning.

## Alex's 2026 T1

- Line 12010 $69,000.00 ($60,000 grossed up 15%); net and taxable income $69,000.00.
- Federal: 14% x $58,523 = $8,193.22 plus 20.5% x $10,477 = $2,147.785, $10,341.005. Basic personal amount $16,452 x
  14% = $2,303.28. Age amount (s. 118(2), 65 by the year's end): $9,208 less 15% of ($69,000 - $46,432) = $3,385.20,
  $5,822.80 x 14% = $815.192. Dividend tax credit 9/13 x $9,000 = $6,230.7692. Federal tax $991.7638. No spouse amount
  (Sam's net income $69,000). Minimum tax: adjusted taxable income $60,000, under the exemption.
- Ontario: 5.05% x $53,891 = $2,721.4955 plus 9.15% x $15,109 = $1,382.4735, $4,103.969. Basic personal amount
  $655.9445; age amount $6,342 less 15% of ($69,000 - $47,210) = $3,268.50, $3,073.50 x 5.05% = $155.21175; dividend tax
  credit 22.895% x $9,000 = $2,060.55. Tax $1,232.26275; no surtax; tax reduction (twice $300 less the tax) nil; health
  premium $600.00. Ontario $1,832.26275.
- Total $2,824.02655, $2,824.03, owed April 30, 2027.

## Sam's 2026 T1

- Line 12010 $69,000.00, none of it split income; net and taxable income $69,000.00 (Sam 54: no age amount).
- Federal $10,341.005 - $2,303.28 - $6,230.7692 = $1,806.9558; Ontario $4,103.969 - $655.9445 - $2,060.55 = $1,387.4745
  plus the $600.00 health premium, $1,987.4745. Total $3,794.4303, $3,794.44.

## Elsewhere

- The household's tax for 2026 $6,618.47, paid from the chequing in 2027 ($120,000.00 to $113,381.53).
- T3 2026: all $120,000 allocated (each slip box 23 $60,000, box 32 $69,000); no tax; cash nil.

The engine agreed with every figure above.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $207,104.11 (the trust's part of the wind-up payout), toHeirs $319,585.64 up by it; no other figure
moves.
