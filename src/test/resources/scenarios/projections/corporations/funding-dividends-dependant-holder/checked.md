# Funding dividends declared on a class a dependant holds a quarter of

Worked from the law before the engine ran (2026-11-11). funding-dividends-trust-holder's plan with no trust: HoldCo's
100 common shares held 75 by Alex and 25 by Sam (16, a dependant).

## The dividends

- A dividend declared on the common shares is paid on each of them alike (OBCA s. 22(6)): Alex's 75 shares receive three
  quarters of it, Sam's 25 a quarter.
- The household needs $100,000 (as funding-dividends-trust-holder): HoldCo declares $100,000 x 100/75 = $133,333.33 (to
  10 places, $133,333.3333333333), a capital dividend: $100,000 to Alex, $33,333.33 to Sam.
- Sam's part leaves the plan (dependants aren't taxed here), warned: DEPENDANT_DIVIDENDS, 2026, $33,333.33.
- HoldCo: cash and CDA $500,000 - $133,333.33 = $366,666.67.

## At Alex's death (December 31, 2026)

- HoldCo is worth $366,666.67: Sam's quarter, $91,666.67, is a dependant's (`familyShares`); Alex's three quarters,
  $275,000, the estate's (its final return and estate figures, as in funding-dividends-trust-holder, the engine's
  existing workings of the shares at a death, read after it ran).

The engine agreed with every figure above worked before it ran.

2026-11-14: the 50% solution's capital dividend is now the one leaving the heirs the most, from none to all the CDA
allows (docs/model/shares-at-death.md, Conventions), not half the lesser of the loss and the gain, so the shares at
death's figures move: `summary.estates[0].nominal.sharesEstateTax` 0 to 4329.39;
`summary.estates[0].nominal.sharesFinalReturnTax` 9151.38 to 2631.53; `summary.estates[0].nominal.sharesWay`
LOSS_CARRY_BACK to FIFTY_PERCENT_SOLUTION; `summary.estates[0].nominal.taxOnShares` 9151.38 to 6960.92;
`summary.estates[0].real.sharesEstateTax` 0 to 4329.39; `summary.estates[0].real.sharesFinalReturnTax` 9151.38 to
2631.53, and what follows from them (46 values). Re-recorded by the engine, not worked again by hand; nothing else
moves.
