# A family trust is paid $100,000 of a $120,000 dividend and pays out only that

family-trust-equal-allocation with OpCo short: Alex and Sam (spouses, both born 1970, retired, no other income) and
Casey (their adult child, a dependant in the plan) are the beneficiaries of their family trust (an inter vivos trust
created January 1, 2026; EQUAL), which holds all of OpCo's common shares. OpCo declares it a $120,000 non-eligible
dividend on December 31, 2026 with $100,000 of cash. Alex also holds one preferred share (redemption value $1, no
dividend) and is owed a nil on-demand shareholder loan, so OpCo's years run in step with the household's (the trust's
payouts then decided as the year starts, from the dividend declared). OpCo carries on no business. 2026 and 2027.
Ontario.

The figures were worked by hand from the law after the engine first ran (it paid out the $120,000 declared while the
T3's slips carried the $100,000 received, the gap this scenario pins), before the fix ran.

## What's paid

- A corporation can't pay a dividend it can't afford (OBCA s. 38(3)): OpCo pays $100,000, the $20,000 left isn't paid or
  received (DIVIDENDS_NOT_PAID, $20,000).
- The trust received $100,000: that's its income (s. 104(2), its dividends received), and all it can pay out. EQUAL:
  Alex $50,000.00, Sam $50,000.00, Casey nothing; paid the day it's received (s. 104(24)), into the household's
  chequing.

## 2026 T3

- Actual dividends $100,000.00; all allocated (s. 104(6)(b), designated under s. 104(19)): taxable income nil, tax nil.
- Slips, each of Alex and Sam (boxes 23, 32, 39): actual $50,000.00, taxable $57,500.00, federal dividend tax credit
  9/13 x $7,500 = $5,192.31. The trust's cash: $100,000 received, $100,000 paid out: nil.

## Alex's 2026 T1 (Sam's is the same)

- Line 12010: $57,500.00 (s. 82(1)(b)(i), 15% gross-up); net and taxable income $57,500.00.
- Federal: 14% x $57,500 = $8,050.00. Basic personal amount $16,452 x 14% = $2,303.28. Dividend tax credit 9/13 x
  $7,500 = $5,192.3077. Federal tax $554.4123. Minimum tax: adjusted taxable income $50,000, under the exemption.
- Ontario: 5.05% x $53,891 = $2,721.4955 plus 9.15% x $3,609 = $330.2235, $3,051.719. Basic personal amount $12,989 x
  5.05% = $655.9445. Dividend tax credit 22.895% x $7,500 = $1,717.125. Tax $678.6495; no surtax; the tax reduction
  ($600) is under it: nil. Health premium on $57,500: $450 + 25% x $9,500, at most $600: $600.00. Ontario $1,278.6495.
- Total $1,833.0618, $1,833.06; the two $3,666.12, paid from the chequing in 2027.

## Elsewhere

- OpCo: its $100,000 of cash paid out; no RDTOH, so no refund.
- The household's chequing: $100,000.00 at the end of 2026, $96,333.88 at the end of 2027.

The engine agreed with every figure above once the fix ran.
