Checked by hand when added (2026-12-08), from the law before the engine ran.

As `dividend-not-paid`, but OpCo's common shares have a stated capital account of $30,000 above their paid-up capital of
nil (`shareClasses[].statedCapital`, OBCA s. 24(1): a grind before the plan, ITA s. 84.1(1)(a), leaves the paid-up
capital below it). OpCo has $60,000 of cash (no income, no returns, no tax) and declares $25,000 a quarter to HoldCo
from March 31, 2026; Alex dies in 2026, so the plan is that year.

OBCA s. 38(3)(b): no dividend may leave the realizable value of OpCo's assets less than its liabilities (none) and its
stated capital of all classes ($30,000, the one class's account; OpCo issues and redeems no shares). So OpCo pays at
most $60,000 - $30,000 = $30,000 in the year. The year's declared dividends are cut latest first: December 31's $25,000
and September 30's $25,000 aren't paid, and June 30's is cut to $5,000; March 31's $25,000 is paid. $30,000 is paid and
received (HoldCo's chequing $30,000 at the year's end, non-eligible dividends between connected corporations, not taxed:
no Part IV tax, OpCo having no dividend refund); OpCo's chequing ends at $30,000, its stated capital; the $70,000
declared and not paid is a DIVIDENDS_NOT_PAID warning, not a shortfall. With the account left out (its paid-up capital,
nil), all $60,000 would be paid, as in `dividend-not-paid`.

The shares at death figures at Alex's death (HoldCo's shares, HoldCo holding OpCo's) are the calculators', on those
balances; only the figures above are checked here.
