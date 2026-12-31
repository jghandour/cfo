Checked by hand (2026-11-30), before the engine ran: salary-owed-at-death-payer-wound-up with OpCo also holding $50,000
of investments (cost $50,000, no return). Jordan, who holds all of OpCo, dies at the end of 2026 with no heir to the
shares, so the estate winds OpCo up on January 1, 2027; Alex, OpCo's employee, inherits the rest and dies at the end of
2027.

- OpCo owes its debts before its shareholders get anything (Business Corporations Act s. 221(1)(a), 238(1)(c), (d)): the
  $60,000 due December 15 is paid in full out of its $30,000 of cash and its investments, sold at their cost (no gain),
  the rest of the pay on December 31, its last day, before the wind-up: `payroll` $63,361.75 with its CPP, 5.95% ×
  ($60,000 − $3,500) = $3,361.75 (no EI, exempt), nothing owed at the year end, no SALARY_NOT_PAID. Alex's 2026 income
  $60,000.
- OpCo has no income to tax (its business starts 2027, the salary deducted): its net assets $80,000 − $63,361.75 =
  $16,638.25 ($31,868.09 of investments less what it owes the government for the pay), what the wind-up distributes
  (`windUp.cash` its net assets less its investments, after what it owes).
- Jordan's shares: $16,638.25, a non-eligible dividend to the estate (s. 84(2)), its 2027 T3 on $19,133.99 grossed up
  15%: federal 14% less 9/13 of the $2,495.74 gross-up, $2,678.76 − $1,727.82 = $950.94; Ontario 5.05% less 15.2283% of
  the gross-up, $966.27 − $380.06 = $586.21: `sharesEstateTax` $1,537.15; the final return's nil (the gain's half under
  Jordan's credits). The estate holds them for Alex: `netWorth.estates` 2027 $16,638.25 − $1,537.15 = $15,101.10, the
  end's `familyShares`.

The engine agreed with every figure above (the household's chequing and Alex's returns are the engine's, not worked
again here).
