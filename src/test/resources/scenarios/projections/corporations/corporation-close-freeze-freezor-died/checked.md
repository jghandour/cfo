# A frozen corporation's closing after the freezor's death: the heir paid

Worked from the law before the engine ran (2026-12-04). ITA s. 54 "proceeds of disposition" (j), 70(6), 84(2), 86(1),
86(2.1)(a), 89(14), 40(1), 38(a), read in src/test/resources/law/.

Alex holds all of OpCo's 100 common shares (paid-up capital $50,000, his cost $10,000) and $1,000 in his chequing
account. OpCo holds $200,000 of cash earning nothing and has never had income: no tax, no RDTOH, no GRIP, no capital
dividend account. On January 1, 2026 Alex freezes it: his common exchanged for frozen shares redeemable for $150,000,
with their $50,000 of paid-up capital (s. 86(2.1)(a)) and his $10,000 cost (s. 86(1)(b)), and he pays OpCo $100 for its
100 new growth shares (their paid-up capital and his cost): his chequing $900, OpCo's cash $200,100. He dies on December
31, 2026; Sam, his spouse, takes his shares (s. 70(6): at his cost, $10,100 in all, no gain on his final return). OpCo
closes on June 30, 2027, its classic freeze having redeemed nothing.

## The winding-up

- The frozen class takes its $150,000: $50,000 of paid-up capital returned and a $100,000 deemed dividend (s. 84(2)).
  The growth class takes the rest, $50,100: $100 of paid-up capital and a $50,000 deemed dividend. With no GRIP (s.
  89(14)) and no capital dividend account (s. 83(2)), both non-eligible: $150,000.
- Sam holds both classes, so she is paid all of it once: $200,100, $50,100 of it capital returned. OpCo's cash after:
  $0.

## Sam's gain

- Proceeds of $50,100 (s. 54 (j): what she got less the deemed dividends) against the $10,100 cost she took from Alex
  (s. 70(6)): a $40,000 capital gain, $20,000 taxable (s. 38(a)). Her 2027 return: $150,000 of non-eligible dividends,
  $172,500 grossed up (15%).

Not checked by hand: the tax on the returns, the benefits, and the years after the closing.

Once the engine ran: it agreed with every figure above. Before the fix (ShareValues.closingFreezeClasses keeping Alex,
dead since 2026, as the holder), the closing paid him: Sam's 2027 dividends and gain were nil, and the $200,100 left the
household.
