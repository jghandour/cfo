Checked by hand (2026-10-26), who funds 2026 (when DividendLedgerTest's rules moved here): HoldCo covers Alex's $100,000
of spending with no cash in the household; Alex is active in its business, Sam isn't and has no exclusion.

- A recipient whose dividends would be split income gets no funding dividends: all $100,000 goes to Alex
  (`corporateFunding.holdco.byPerson`), non-eligible (HoldCo has no CDA or GRIP). Sam's only dividend is the declared
  $10,000, split income (the TOSI warning; `splitIncome` 11,500 grossed up).
