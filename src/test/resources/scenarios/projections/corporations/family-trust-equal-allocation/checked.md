# A family trust pays out $120,000 of non-eligible dividends equally

Worked from the law before the engine ran (2026-11-11). Alex and Sam (spouses, both born 1970, retired, no other income)
are the beneficiaries of their family trust with Casey, their adult child (born 2006, a dependant in the plan: no return
here). The trust (an inter vivos trust created January 1, 2026; its allocation left out, so EQUAL) holds all of OpCo's
common shares; OpCo pays it a $120,000 non-eligible dividend on December 31, 2026. OpCo carries on no business. The plan
runs 2026 and 2027 (both live to 57). Ontario.

## The allocation (the plan's convention, EQUAL)

All of the year's income is paid out, equally among the beneficiaries alive with an income interest, the dependants left
out: Alex $60,000.00, Sam $60,000.00, Casey nothing, so no TRUST_DEPENDANT_ALLOCATION warning. Paid the day it's
received (s. 104(24): paid in the year), into the household's cash-flow account (the chequing).

## 2026 T3

- Actual dividends (line 3) and total income $120,000.00; gross-up (s. 82(1)(b)(i)(B), 15%) $18,000.00.
- Paid to the beneficiaries: designated under s. 104(19), so each one's is a taxable dividend received by them, and the
  trust deducts the whole of it (s. 104(6)(b)): on the T3, allocated at the actual amount (line 47, $120,000.00) and no
  gross-up on what it keeps (line 31 nil), the same nil. Taxable income nil; no tax (line 50 nil); minimum tax nil
  (adjusted taxable income nil). Nothing to pay in 2027. (The T3's lines as the form has them, corrected once the
  engine's were read; no figure moved.)
- Slips (T3 slip boxes 23, 32, 39), each of Alex and Sam: actual $60,000.00, taxable $69,000.00, federal dividend tax
  credit 9/13 x $9,000 = $6,230.77.
- The trust's cash at the end of 2026 and 2027: $120,000 received, $120,000 paid out: nil.

## Alex's 2026 T1 (Sam's is the same)

- Line 12010 (taxable amount of other than eligible dividends): $69,000.00 ($60,000 actual, s. 82(1)(b)(i)); net and
  taxable income $69,000.00.
- Federal: 14% x $58,523 = $8,193.22 plus 20.5% x $10,477 = $2,147.785, $10,341.005. Basic personal amount $16,452 (net
  income under the phase-out's start) x 14% = $2,303.28. No spouse amount (Sam's net income $69,000 exceeds it).
  Dividend tax credit (s. 121(b), 9/13 of the gross-up): $9,000 x 9/13 = $6,230.7692. Federal tax $1,806.9558,
  $1,806.96. Minimum tax: adjusted taxable income $60,000 (no gross-up), under the exemption: none.
- Ontario: 5.05% x $53,891 = $2,721.4955 plus 9.15% x $15,109 = $1,382.4735, $4,103.969. Basic personal amount $12,989 x
  5.05% = $655.9445. Dividend tax credit (Taxation Act, 2007 s. 19.1, 22.895% of the gross-up) $2,060.55. Tax
  $1,387.4745. No surtax (under $5,818). Tax reduction (s. 20(1)): twice the personal amount ($300 basic; Casey, 20, no
  qualified dependant under 18) is $600, under the tax: nil. No LIFT credit (no employment income). Health premium on
  taxable income $69,000: $450 + 25% x $21,000, at most $600: $600.00. Ontario $1,987.4745, $1,987.48.
- Total tax $3,794.4303, $3,794.44, owed on April 30, 2027 (no withholding on dividends, no instalments in the first
  year), paid from the chequing in 2027.

## Elsewhere

- OpCo: $150,000 cash, the dividend leaves $30,000; no RDTOH, so no dividend refund.
- The household's chequing: $120,000.00 at the end of 2026; in 2027 less the two balances ($7,588.88).
- 2027: nothing paid or received by the trust, so its T3 is nil.

The engine agreed with every figure above.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $30,000.00 (the trust's part of the wind-up payout), toHeirs $141,526.12 up by it; no other figure
moves.
