# A family trust pays fixed shares, one to a dependant, and keeps the rest

Worked from the law before the engine ran (2026-11-11). The plan of family-trust-equal-allocation (Alex and Sam, spouses
born 1970 with no other income; Casey, their adult child born 2006, a dependant in the plan; OpCo pays the trust a
$120,000 non-eligible dividend on December 31, 2026), but the trust's allocation is SHARES: Alex 50%, Casey 25%; Sam, a
beneficiary, is named no share. Ontario.

## The allocation

- Alex $60,000.00 into the household's chequing; Casey $30,000.00, which leaves the plan (a dependant has no return
  here), warned (TRUST_DEPENDANT_ALLOCATION, 2026, $30,000); Sam nothing. The trust keeps $30,000.00.

## 2026 T3

- Actual dividends (line 3) and total income $120,000.00; allocated $90,000.00 (Alex's and Casey's slips, designated
  under s. 104(19): box 23 $60,000 and $30,000, box 32 $69,000 and $34,500); kept $30,000.00, its gross-up (s.
  82(1)(b)(i)(B), 15%) $4,500.00: net and taxable income $34,500.00.
- Federal: 33% x $34,500 = $11,385.00 (s. 122(1)(a)); dividend tax credit 9/13 x $4,500 = $3,115.3846; $8,269.6154.
  Minimum amount 20.5% x $30,000 (no gross-up) = $6,150.00, under it: none.
- Ontario (s. 7.1(1)(a), 20.53%): $34,500 x 20.53% = $7,082.85; dividend tax credit 22.895% x $4,500 = $1,030.275; no
  surtax (s. 16(5)); $6,052.575.
- Total tax (line 50) $14,322.1904, $14,322.19, paid March 31, 2027.
- Cash: $120,000 received less $90,000 paid out, $30,000.00 at the end of 2026; less the tax, $15,677.81 at the end of
  2027 ($15,677.8096).

## Alex's 2026 T1

- Line 12010 $69,000.00 ($60,000 actual); net and taxable income $69,000.00.
- Federal: $10,341.005 on it (as in family-trust-equal-allocation), less the basic personal amount $2,303.28, the spouse
  amount (Sam's net income nil: $16,452 x 14%) $2,303.28 and the dividend tax credit $6,230.7692: nil (the credits are
  non-refundable).
- Ontario: $4,103.969 less the basic personal amount $655.9445, the spouse amount ($11,029, Sam's net income under
  $1,103, x 5.05%) $556.9645 and the dividend tax credit $2,060.55: $830.51. No surtax; tax reduction ($600 less
  $830.51) nil; health premium $600.00. Ontario $1,430.51 (total $1,430.51), owed April 30, 2027.

## Sam's 2026 T1

- No income: no tax.

## Elsewhere

- The household's chequing: $60,000.00 at the end of 2026; $58,569.49 at the end of 2027, after Alex's balance.

The engine agreed with every figure above.

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $30,000.00 (the trust's part of the wind-up payout), toHeirs $88,434.49 up by it; no other figure
moves.

## 2026-11-11: the trust's cash and investments in the heirs' figures

At the end of the plan the heirs' figures count what the trust holds for the family, untaxed at the death as its shares
are: its cash $15,677.81 and investments $0.00 at the last year's end, less the T3 tax it still owes, $0.00
(docs/model/trusts.md). familyShares $30,000.00 to $45,677.81, toHeirs $88,434.49 to $104,112.30 (real the same, the
plan's inflation nil). No other figure moved.
