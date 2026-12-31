# Funding dividends declared on a class two taxpayers share

Worked from the law before the engine ran (2026-11-11): funding-dividends-dependant-holder's plan with Sam a taxpayer,
Alex's spouse: HoldCo's 100 common shares held 60 by Alex and 40 by Sam, both 60, both active in it.

## The dividends

- A dividend declared on the common shares is paid on each of them alike (OBCA s. 22(6)): Alex's 60 shares receive 60%
  of it, Sam's 40 shares 40%. The household's taxpayers hold the whole class, so all of it is the household's.
- The household needs $100,000 on January 1: HoldCo declares a $100,000 capital dividend (its CDA $500,000), $60,000 to
  Alex and $40,000 to Sam. Before this change the engine levelled their incomes (both nil) and paid $50,000 each, as
  though each held a class alone.
- Capital dividends aren't income (s. 83(2)): no tax on either return for them.
- HoldCo: cash and CDA $500,000 - $100,000 = $400,000.

## At the deaths (December 31, 2026)

- The engine's existing workings of the shares at a death, read after it ran (not hand-checked here).

The engine agreed with every figure above worked before it ran.

2026-11-14: the 50% solution's capital dividend is now the one leaving the heirs the most, from none to all the CDA
allows (docs/model/shares-at-death.md, Conventions), not half the lesser of the loss and the gain, so the shares at
death's figures move: `summary.estates[0].nominal.sharesEstateTax` 0 to 4329.39;
`summary.estates[0].nominal.sharesFinalReturnTax` 10815.78 to 5320.46; `summary.estates[0].nominal.sharesWay`
LOSS_CARRY_BACK to FIFTY_PERCENT_SOLUTION; `summary.estates[0].nominal.taxOnShares` 10815.78 to 9649.85;
`summary.estates[0].real.sharesEstateTax` 0 to 4329.39; `summary.estates[0].real.sharesFinalReturnTax` 10815.78 to
5320.46, and what follows from them (76 values). Re-recorded by the engine, not worked again by hand; nothing else
moves.
