# An estate freeze's new shares to a family trust that excludes designated persons

estate-freeze-to-trust with the trust's terms barring a beneficiary from its income and capital while they're a
designated person (designatedPersonsExcluded). Worked from the law by comparison with estate-freeze-minor-child after
the engine ran (2026-11-11): ITA s. 74.4(4), read in src/test/resources/law/.

- s. 74.4(4): the transfer's main purpose isn't considered to benefit Kid, since (a) Kid's only interest in HoldCo is a
  beneficial interest in shares the trust holds, (b) by the trust's terms Kid can't receive or use its income or capital
  while a designated person in respect of Alex, and (c) nothing was paid to Kid or deducted by the trust for Kid
  meanwhile (the trust receives nothing, and pays a designated person nothing while one). So s. 74.4(2) deems Alex no
  interest.
- Alex's 2027 return: estate-freeze-minor-child's less the $32,617.89 of interest, all at the top rates: federal 33%,
  $10,763.90; Ontario 13.16% with the 56% surtax, 20.5296%, $6,696.33. Total tax $261,625.75 - $17,460.23 = $244,165.52
  (net federal $149,698.68, Ontario $94,466.84 with the $900 health premium); taxable income $545,075.00. No tax settled
  in 2027, so the chequing ends 2027 at $5,261.50.
- The trust's T3s are nil.

The engine agreed with every figure above.

Reworked from the law by an independent review of slice 5 (2026-11-11), not from the engine: it agrees with every figure
above (to a cent of line rounding in its own working; the engine works the T1 exactly).

## 2026-11-11: the trust at the last death (slice 9)

The trust's shares stay the trust's at the last death, held for its beneficiaries, the plan's people: the heirs' figures
count them as a dependant's shares are counted, their part of the corporations' wind-up untaxed in the household's
hands. familyShares $99,275.00 (the trust's part of the wind-up payout), toHeirs $950,620.98 up by it; no other figure
moves.

2026-12-04, a freeze's subscription paid in (docs/model/corporations.md, Freezes): Family trust pays HoldCo $100 for the
freeze's new shares, from outside the plan (the trust's own money), on the freeze's day, into its cash and its capital
stock (the new shares' paid-up capital), not its retained earnings. What follows from it moves with it:
`summary.estates[0].nominal.sharesEstateTax` $443,455.59 to $443,459.53; `summary.estates[0].nominal.taxOnShares`
$443,455.59 to $443,459.53; `summary.milestones[1].nominal.afterTaxEstate` $652,055.91 to $652,051.97;
`summary.milestones[1].nominal.combined` $1,215,261.50 to $1,215,361.50; `summary.milestones[1].nominal.corporations`
$1,210,000 to $1,210,100; `summary.milestones[1].nominal.familyShares` $99,275 to $99,375;
`summary.milestones[1].nominal.toHeirs` $751,330.91 to $751,426.97; `summary.milestones[1].nominal.total` $1,215,261.50
to $1,215,361.50; 34 more, nominal and real, each following from the subscription.
