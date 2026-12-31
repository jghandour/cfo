Checked by hand (2026-12-10) from ITA ss. 123.3, 129(1), (3), 186(1)(b), (4), 249(1)(a), and Taxation Act, 2007
(Ontario) s. 29.

HoldCo (`taxYearEnd: --06-30`, wholly owned by Alex) owns 100% of OpCo (`taxYearEnd: --12-31`), so OpCo and HoldCo are
connected (s. 186(4)). OpCo opens 2026 with $38,333 NERDTOH and $1,000,000 savings earning 5% interest/year, and pays
HoldCo two non-eligible dividends: $90,000 on 2026-11-15 and $30,000 on 2027-03-15. Both fall inside HoldCo's
`2026-07-01` to `2027-06-30` taxation year, testing both orderings of payer and recipient year ends:

- The 2026-11-15 dividend comes from OpCo's 2026 year ending 2026-12-31 (which closes before HoldCo's 2027-06-30 year).
- The 2027-03-15 dividend comes from OpCo's 2027 year ending 2027-12-31 (which closes after HoldCo's 2027-06-30 year,
  reassessing HoldCo's Part IV tax across year ends on OpCo's close and converging in the plan's fixed-point pass).

## OpCo 2026 (`2026-01-01` to `2026-12-31`)

- Interest income = 5% x $1,000,000 = $50,000 (AII).
- Tax: Federal 38.67% ($19,333) + Ontario 11.5% ($5,750) = $25,083.
- NERDTOH: opening $38,333 + 30 2/3% x $50,000 ($15,333) = $53,666.
- Dividend refund on $90,000 paid 2026-11-15: min($53,666, $90,000 x 38 1/3%) = $34,500; closing NERDTOH = $19,166.

## OpCo 2027 (`2027-01-01` to `2027-12-31`)

- Interest income = 5% x $1,050,000 = $52,500 (AII).
- Tax: Federal 38.67% ($20,300) + Ontario 11.5% ($6,038) = $26,338.
- NERDTOH: opening $19,166 + 30 2/3% x $52,500 ($16,100) = $35,266.
- Dividend refund on $30,000 paid 2027-03-15: min($35,266, $30,000 x 38 1/3%) = $11,500; closing NERDTOH = $23,766.

## HoldCo 2027 (`2026-07-01` to `2027-06-30`)

- Connected dividends received: $90,000 (from OpCo's 2026 year, dividend refund $34,500) + $30,000 (from OpCo's 2027
  year, dividend refund $11,500).
- Part IV tax (s. 186(1)(b)): 100% x $34,500 + 100% x $11,500 = $46,000; added in full to HoldCo's closing NERDTOH
  ($46,000).
