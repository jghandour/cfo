Checked by hand when added (2026-10-30).

HoldCo (Alex's, $10,000 of cash, no CDA) declares a $10,000 capital dividend to Alex on July 1, 2026. OpCo (HoldCo's,
$10,000 of cash, a $10,000 CDA) declares a $10,000 capital dividend to HoldCo on December 1, 2026. No income, returns or
inflation. A dividend is a capital dividend "to the extent of the corporation's capital dividend account immediately
before" it became payable (ITA s. 83(2)(a)), and the CDA counts only what the corporation received before then (s. 89(1)
"capital dividend account" (b): dividends received "in the period", which ends "immediately before the particular
time").

- HoldCo's CDA on July 1 is nil, so the whole $10,000 is past it. HoldCo elects under s. 184(3) to treat it as a
  separate taxable dividend (CAPITAL_DIVIDENDS_ELECTED_TAXABLE $10,000, no EXCESSIVE_CAPITAL_DIVIDEND): Alex receives a
  $10,000 non-eligible dividend, grossed up 15% to $11,500 of taxable income. The dividend tax credit is 9.0301% +
  2.9863% of $11,500 = $1,038.46 + $343.42 = $1,381.88; the basic personal amounts leave no tax.
- OpCo's $10,000 on December 1 is within its $10,000 CDA: OpCo's CDA closes at nil. HoldCo's CDA adds the $10,000
  received and takes nothing off for July's dividend (none of it was a capital dividend): it closes 2026 at $10,000.
- Tested against the year's whole CDA, as the engine did before, July's dividend was tax-free and HoldCo's CDA closed at
  nil.
