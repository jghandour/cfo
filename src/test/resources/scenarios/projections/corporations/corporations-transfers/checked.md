Checked by hand (2026-11-01), a corporation's budget transfers: one from a named account, one from its cash-flow account
by default, each moving only what its source holds (docs/model/corporations.md: a transfer moves what it can fund).

HoldCo holds $70,000 in chequing (its cash-flow account) and a $10,000 fund at its cost, nothing growing. It transfers
$50,000 from chequing into the fund on March 1 and $60,000 more on June 1, that one naming no source. Alex dies at the
end of 2026.

- March 1: $50,000 from chequing, leaving $20,000.
- June 1: from the cash-flow account, chequing, which holds $20,000: $20,000 moves, chequing is empty. Nothing is sold
  to make up the rest (the fund is the transfer's target).
- The fund closes at $10,000 + $70,000 = $80,000, its cost base the same. No tax.
