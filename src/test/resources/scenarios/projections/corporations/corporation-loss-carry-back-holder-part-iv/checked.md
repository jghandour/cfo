Checked by hand when added (2026-10-29), against ITA s. 186(1)(b) (a connected holder's Part IV is "that proportion of
the payer corporation's dividend refund ... for its taxation year in which it paid the dividend" that the dividend it
received is of all the taxable dividends the payer paid that year), s. 129(1) and (4), s. 111(1)(a), s. 152(6) and s.
160.1(1), read at Justice Laws.

corporation-loss-carry-back-past-refund with OpCo held by HoldCo (100 common shares; Alex holds HoldCo): OpCo holds
$1,000,000 in cash at 5%, pays HoldCo a $100,000 non-eligible dividend on 2027-07-01, and in 2028 $250,000 of investment
counsel. HoldCo holds $0 in cash at 0%. Both in one associated group; no inflation; Alex dies in 2028.

OpCo is that scenario's HoldCo, figure for figure (the dividend goes to a corporation rather than Alex; nothing in its
own return depends on who receives it): 2026 tax $25,083.33 and $15,333.33 into its non-eligible RDTOH; 2027 tax
$24,272.26 before its dividend refund of $30,170.86 (the RDTOH at the year end, under 38⅓% × $100,000); 2028's
$207,134.97 non-capital loss carried back to all of 2026's and 2027's taxable income, so 2027's RDTOH at the year end is
$0 and so is its refund: `lossCarryBack.refund` $25,083.33 + $24,272.26 − $30,170.86 = $19,184.73; net assets
$791,248.29 at the end of 2028.

HoldCo:
- 2027: Part IV on OpCo's dividend, connected (s. 186(4): it controls OpCo): $30,170.86 × $100,000 / $100,000 =
  $30,170.86, into its non-eligible RDTOH (OpCo's refund came from its non-eligible RDTOH). No other income: net tax
  $30,170.86, owing at the year end; net assets $100,000 − $30,170.86 = $69,829.14.
- 2028: it pays 2027's balance ($30,170.86; cash $69,829.14) and has no tax of its own. OpCo's 2027 refund reassessed to
  $0 (s. 152(6)), HoldCo's 2027 Part IV is $0 × 100% = $0: `payersCarryBackTax` −$30,170.86 (left out of the year's
  corporate tax, as OpCo's refund is), so it's owed `taxOwing` −$30,170.86 and its net assets are $69,829.14 +
  $30,170.86 = $100,000. Its rows stay as filed, as OpCo's do: 2027's closes its RDTOH at $30,170.86, so 2028's opening
  $30,170.86 comes off in `lossCarryBackReductions.nonEligibleRdtoh` $30,170.86, closing at $0.
- The corporations' net assets at Alex's death: $791,248.29 + $100,000 = $891,248.29 (`netWorth.corporations`).

Alex's shares, wound up after 2028: OpCo pays HoldCo its $791,248.29 as a non-eligible dividend with no refund (its
RDTOH is $0), so HoldCo owes no Part IV on it, and HoldCo pays out $100,000 + $791,248.29 = $891,248.29 with no refund
of its own (RDTOH $0): the shares are worth $891,248.29, all gain (no cost base). On the final return (Alex has no other
income; minimum tax doesn't apply in the year of death, s. 127.55), taxable income $445,624.15:
- Federal: $8,193.22 + 20.5% × $58,522 = $11,997.01 + 26% × $64,395 = $16,742.70 + 29% × $77,042 = $22,342.18 + 33% ×
  $187,142.15 = $61,756.91, less 14% × $14,829 (the basic amount at its minimum past $258,482) = $2,076.06: $118,955.96.
- Ontario: $2,721.50 + 9.15% × $53,894 = $4,931.30 + 11.16% × $42,215 = $4,711.19 + 12.16% × $70,000 = $8,512.00 +
  13.16% × $225,624.15 = $29,692.14, less $655.94: $49,912.19; surtax 20% × $44,094.19 = $8,818.84 and 36% ×
  $42,466.19 = $15,287.83; health premium $900: $74,918.86.
- `sharesFinalReturnTax` $193,874.82; this change doesn't move it (below).

Before this check, HoldCo kept its 2027 Part IV: net assets $69,829.14 and an RDTOH of $30,170.86 at the end of 2028.
The shares came to the same $891,248.29 (its wind-up's refund of $30,170.86 paid out what the Part IV took), but the
corporations' net worth was $30,170.86 less, $861,077.43.
