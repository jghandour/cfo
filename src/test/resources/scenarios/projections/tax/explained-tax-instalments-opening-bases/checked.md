# The first year's instalments from the opening's bases and net tax owing (s. 156(1), 156.1, 161(4.01))

Worked from the law before the engine ran (2026-12-11). Alex and Sam, a couple neither of whom supports the other
(`supporterIds` empty), both born January 1, 1976, retired, with no income in the plan, open 2026 with their 2025
returns' figures: Alex's net tax owing $9,000, 2024's $6,000, 2025's instalment bases Part I $6,000, Part I.2 $1,000 and
Ontario $3,000 (`opening.netTaxOwing`, `netTaxOwingYearBefore`, `instalmentBases`), paying as CRA's reminders ask (AUTO,
the default); Sam's net tax owing $8,000, 2024's $2,000, bases Part I $10,000.02, Part I.2 $2,000 and Ontario $4,000.02,
paying the prior-year option every quarter (QUARTERLY). Inflation nil, Ontario. ITA s. 156(1), 156.1(1), (2)(b),
161(4.01), 180.2(6), Reg. 5300; Taxation Act, 2007 s. 115(1), (3); Interpretation Act s. 26; read in
src/test/resources/law/, with `tax/personal/payments.json` and `holidays/federal.json`. Only 2026's instalments are
checked here (the explained trace's `TaxInstalment` flows and the year's `taxInstalments`); the rest is the engine's.

## The law

- s. 156(1): on March 15, June 15, September 15 and December 15, (a)(ii) a quarter of the preceding year's instalment
  base, or (b) March and June a quarter of the second preceding year's, September and December half of the amount, if
  any, by which the preceding year's exceeds half of the second preceding year's. s. 180.2(6) applies it to Part I.2's
  tax on its own base, Ontario's s. 115(1) the same to its own tax on its base (s. 115(3)); each day's amount is each
  tax's, at the cent, the day's their total.
- s. 161(4.01)(d): the amounts in the Minister's notices, which CRA works as (b) on net tax owing (s. 156.1(1)); sent
  where either preceding year's net tax owing is over $3,000 (s. 156.1(2)(b)).
- March 15, 2026 is a Sunday: paid Monday, March 16 (Interpretation Act s. 26); June 15, September 15 and December 15
  are weekdays.

## Alex (AUTO: the reminders)

2025's $9,000 is over $3,000, so the reminder is sent. March 16 and June 15: a quarter of 2024's $6,000, $1,500.00 each.
September 15 and December 15: half of what $9,000 exceeds half of $6,000 by, ($9,000 − $3,000) / 2 = $3,000.00 each.
$9,000.00 in all. (The bases' prior-year option, $1,500.00 + $250.00 + $750.00 = $2,500.00 a day, isn't what AUTO pays.)

## Sam (QUARTERLY: the prior-year option on each base)

Each day, a quarter of each 2025 base at the cent: Part I $10,000.02 / 4 = $2,500.005, $2,500.01; Part I.2 $2,000 / 4 =
$500.00; Ontario $4,000.02 / 4 = $1,000.005, $1,000.01; the day's $4,000.02, nothing withheld to take off (no income).
One summed base, $16,000.04 / 4, would give $4,000.01. On March 16, June 15, September 15 and December 15: $16,000.08 in
all.

## The year

`years[0].nominal.taxInstalments`: $9,000.00 + $16,000.08 = $25,000.08, paid from the chequing account.
