# Funding dividends declared on a class a family trust holds half of

Worked from the law before the engine ran (2026-11-11). corporate-funding's plan (Alex, 60, retired January 1, 2026,
spending $100,000 in the year, nothing but HoldCo to draw on; no inflation or returns; Ontario), with HoldCo's 100
common shares held 50 by Alex and 50 by Alex's family trust (an inter vivos trust created January 1, 2026, Sam (16, a
dependant) its beneficiary, keeping all it receives), HoldCo holding $500,000 of cash and a $500,000 capital dividend
account, funding by capital dividends only, and Alex dying December 31, 2026 (the plan's one year).

## The dividends

- A dividend declared on the common shares is paid on each of them alike (each share of a class the same as every other,
  OBCA s. 22(6)): Alex's 50 shares receive half of it, the trust's 50 the other half.
- Alex has no income and no other money, so the household needs $100,000 (no tax: a capital dividend isn't income, s.
  83(2); no sales tax credits in the first year, the plan has no 2025 return). HoldCo declares $200,000, a capital
  dividend (within its $500,000 CDA, s. 83(2)(a)): $100,000 to Alex, $100,000 to the trust.
- HoldCo: cash $500,000 - $200,000 = $300,000; CDA $500,000 - $200,000 = $300,000.

## The trust

- Its capital dividend is no income (s. 83(2)): its 2026 T3 is nil. It keeps the $100,000 (cash at the year end).

## At Alex's death (December 31, 2026)

- HoldCo is worth its $300,000 of cash; the trust's half and its cash are held for the family: `familyShares` $150,000 +
  $100,000 = $250,000. Alex's half, $150,000, is in the secondary will's estate (`shares`). Its final return's tax on
  them and the estate's figures follow the engine's existing workings of the shares at a death (not this change's; read
  from the engine after it ran: `sharesFinalReturnTax` $1,033.44, the loss carry-back way).

The engine agreed with every figure above worked before it ran.

2026-11-14: the 50% solution's capital dividend is now the one leaving the heirs the most, from none to all the CDA
allows (docs/model/shares-at-death.md, Conventions), not half the lesser of the loss and the gain, so the shares at
death's figures move: `summary.estates[0].nominal.sharesEstateTax` 0 to 277.16;
`summary.estates[0].nominal.sharesFinalReturnTax` 1033.44 to 733.44; `summary.estates[0].nominal.sharesWay`
LOSS_CARRY_BACK to FIFTY_PERCENT_SOLUTION; `summary.estates[0].nominal.taxOnShares` 1033.44 to 1010.6;
`summary.estates[0].real.sharesEstateTax` 0 to 277.16; `summary.estates[0].real.sharesFinalReturnTax` 1033.44 to 733.44,
and what follows from them (42 values). Re-recorded by the engine, not worked again by hand; nothing else moves.

2026-11-30: the wind-up's split by s. 84(2)'s words (docs/model/conventions.md, Splitting an amount at the cent: what
each holder is paid first, its dividend within it, each kind within its dividend, `WindUpPaidOut.kindsWithin`) moved a
cent between the deceased's shares and the family's: the estate's shares (`shares`, `secondaryWill`) $150,000.01 to
$150,000.00, exactly 37.5% of the $400,000.00 payout, where each line split on its own had left the deceased a cent of
the family's; `familyShares` $249,999.99 to $250,000.00, the after-tax estate $148,989.42 to $148,989.41 (each year it's
shown).
