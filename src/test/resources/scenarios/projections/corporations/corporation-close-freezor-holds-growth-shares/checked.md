Checked by hand (2026-12-04), worked from the law before the engine ran: a freezor who subscribes for the freeze's new
shares too, paid once for both classes at the corporation's closing (ITA s. 86(1), 86(2.1)(a), 84(2), 89(14), 54
"proceeds of disposition" (j), 40(1), 38(a); read in src/test/resources/law/).

Alex holds HoldCo's 100 common shares (paid-up capital $50,000, his cost $10,000) and $1,000 in his chequing account.
HoldCo holds $200,000 of cash earning nothing and has never had income: no tax, no RDTOH, no GRIP, no capital dividend
account. Its freeze takes effect on January 1, 2027 at an appraised $150,000, and Alex himself subscribes for the 100
new common shares for $100. HoldCo closes on June 30, 2027 (wasting freeze, nothing redeemed before).

- The freeze: Alex's common shares are exchanged for frozen preferred shares redeemable for $150,000, with the exchanged
  shares' $50,000 of paid-up capital (s. 86(2.1)(a)) and his $10,000 cost (s. 86(1)(b)); no s. 86(2) benefit, the new
  shares being his own. He pays HoldCo $100 for the new common shares on the freeze's day: their paid-up capital and his
  cost. His chequing account $900, HoldCo's cash $200,100.
- The closing pays out HoldCo's $200,100, nothing owed. The frozen class takes its $150,000 first: $50,000 of paid-up
  capital returned and a $100,000 deemed dividend (s. 84(2)). The new common shares take the rest, $50,100: $100 of
  paid-up capital and a $50,000 deemed dividend. With no GRIP (s. 89(14)) and no capital dividend account (s. 83(2)),
  both dividends are non-eligible: $150,000. Alex holds both classes, so he is paid once: $200,100, $50,100 of it
  capital returned (`paidUpCapitalReturned`). HoldCo's cash after: $0.
- Alex's gain: proceeds of $50,100 (s. 54 "proceeds of disposition" (j): what he got less the deemed dividends) against
  his $10,100 cost of both classes, a $40,000 capital gain (`sharesGainOrLoss`), $20,000 taxable (s. 38(a)). His 2027
  return: $150,000 of non-eligible dividends, $172,500 grossed up (15%).

Not checked by hand: the tax on Alex's returns, the benefits, and the years after the closing.

Once the engine ran: it agreed with every figure above. Without the fix in ShareValues.windUpShares (Alex listed once
for the frozen shares and again for the new ones), the closing paid him his whole part twice: HoldCo's cash went to
-$200,100, his dividends to $300,000, his capital returned to $100,200 and his gain to $80,000.
