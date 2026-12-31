Checked by hand when added (2026-10-26): non-registered-realize-gains with UNREALIZED_GAINS in place of $20,000.

- The account holds $100,000 at a $50,000 cost base and earns nothing, so all of its gain on December 31 2026 is
  $50,000: `harvestedGain` 50,000, taxable capital gain 25,000 (half, tax/personal/2026/federal.json), net income 25,000
  (nothing else).
- Tax $2,103.28: the personal tax calculator's for a 60-year-old in Ontario with $50,000 of capital gains in 2026
  (`/api/v1/personal/tax`, `capitalGains` 50,000), its after-tax $47,896.72.
- The cost base rises to $100,000 and the tax is drawn from the account at no further gain, leaving $97,896.72 at that
  cost: no gain left at Alex's death.
