---
title: "Share classes and declared dividends"
order: 17
---

For a corporation with more than one class of shares (say voting common shares for the owner and discretionary shares
for the spouse and children), list on its *Shares & dividends* tab on the **Businesses** view, in order:

1. **Its classes**, each with its *Paid-up capital* (T2 Schedule 50; it comes back tax-free on a redemption or wind-up),
   and for a preferred class *Redemption value* (what its shares are worth, fixed at a freeze), and *Receives remaining
   property* (under class options): whether its shares carry the right to receive what's left of the corporation on
   articles (its corporations statute requires at least one class to carry it). A wind-up pays each redemption value
   first and the rest to the classes that have it, by their shares. None chosen on any class: a sole class has it, else
   the classes without a redemption value (a convention); a plan whose classes held all have a redemption value and none
   has it is refused. A preferred class's shares vote unless it is *Non-voting*: then they count for no one's control,
   connection or affiliation, their value still counting. A non-voting class with a redemption value can also give its
   terms for a specified class (whether it's convertible or exchangeable, whether its dividend is fixed, the most its
   yearly rate can be, the day its shares were issued, from 2006, and what they were issued for): one not convertible,
   with a fixed dividend capped at no more than the prescribed rate on that day and a redemption value no more than what
   it was issued for, is a specified class (ITA s. 256(1.1)), which doesn't count for association.
2. **Its shareholders**, each with their shares in each class (what they cost, when they were acquired, and how they
   pass at death: by default under a secondary will; a class's shares under each will are two rows), and the *Active
   (TOSI)* and *TOSI excluded* boxes (see [TOSI](../planning/tosi.md)). A corporation held by another (an OpCo held by a
   HoldCo) is a shareholder too: when the OpCo closes, the paid-up capital it gets back is what its shares sold for, so
   it has a gain over their cost, or a loss below it, less the dividends it received on them (ITA s. 112(3)(b)); the API
   takes those received before the plan as `dividendsReceivedBefore` (on a corporation's holding only, in the plan file
   / API). A person's loss on their shares is less the capital dividends they received on them, past the loss less the
   taxable dividends on them (ITA s. 112(3)(a)); the API takes those received before the plan as
   `capitalDividendsReceivedBefore` and `taxableDividendsReceivedBefore` (in the plan file / API on corporate
   shareholdings, or under *Advanced* on listed non-registered holdings). Give every one received before the plan: the
   plan leaves out the capital dividends (and a corporation's taxable ones too) where the holder, with those not at
   arm's length with them, held {source "ITA s. 112(3.01)(a)": 5%} or less of each class, as the plan has the holders at
   its start, and owned the shares throughout the {source "ITA s. 112(3.01)(b)": 365 days} before they're given up (ITA
   s. 112(3.01)), from the day they acquired them (*Owned since*, `ownedSince`: the latest, if acquired on several; on
   or before the start date; empty, the start date). When the OpCo winds up into it and hands over its investments, the
   HoldCo's cost of those it held when the HoldCo last acquired control of it is raised (the bump, ITA s. 88(1)(d)): the
   API takes their value and cost then as the HoldCo's `lastAcquiredControl` among the OpCo's shareholders
   (`investmentsFairMarketValue`, `investmentsCostAmount`, in the plan file / API).
3. **The dividends declared** on a class: eligible, non-eligible or capital, shared among its holders by their shares.
   Yours and your spouse's become income (as split income in a TOSI year); a corporation holding the class receives it
   tax-free (Part IV aside); a child's share leaves the plan (flagged, not taxed here). A class can be paid out of a
   pool instead of a fixed amount (*Amount rule*): the whole CDA (a capital dividend), the GRIP (eligible), or the
   dividends that recover the ERDTOH (eligible) or the NERDTOH (non-eligible), what the pool holds (the GRIP and the
   RDTOH at the year's end, with the year's income, which the law measures the year's dividends against), spread over
   the year's payments; not a class a child holds.

At a first death the spouse takes your shares at what they cost you (ITA s. 70(6)), where you both lived in Canada
immediately before it; else at their value, the gain on your final return (s. 70(5)). Your legal representative can
elect, share by share, to have some of them taxed at their value anyway (s. 70(6.2)): the gain fills your final return's
low brackets and uses your losses, and the spouse's cost of those shares is their value. In a freeze's subscribers
table, enter how many under *Elected out of rollover* (for regular shareholdings, set
`sharesElectedOutOfSpousalRollover` in the plan file / API): a holder's holdings of one class are one pool, and the plan
elects at most what's held at the death (a wasting freeze's redemptions leave fewer frozen shares).

## Fields

- `Corporation.ShareClass.Common.paidUpCapital`: the class's paid-up capital (T2 Schedule 50), returned tax-free on a
  redemption or wind-up.
- `Corporation.ShareClass.Discretionary.paidUpCapital`: the class's paid-up capital (T2 Schedule 50), returned tax-free
  on a redemption or wind-up.
- `Corporation.ShareClass.Preferred.paidUpCapital`: the class's paid-up capital (T2 Schedule 50), returned tax-free on a
  redemption or wind-up.
- `Corporation.ShareClass.Common.statedCapital`: the class's stated capital account, from the balance sheet or the share
  register (its corporations statute keeps one for each class), where it isn't the paid-up capital: a sale of shares to
  a corporation you control (ITA s. 84.1(1)(a)) or a rollover (ITA s. 85(2.1)) can leave the paid-up capital below it.
  Its dividends and purchases of its shares mustn't leave its assets short of it (under its corporations statute's
  solvency tests); a redemption takes the redeemed shares' part of it, and a freeze moves the frozen shares' part to the
  frozen class. Empty: the paid-up capital.
- `Corporation.ShareClass.Discretionary.statedCapital`: the class's stated capital account, from the balance sheet or
  the share register (its corporations statute keeps one for each class), where it isn't the paid-up capital: a sale of
  shares to a corporation you control (ITA s. 84.1(1)(a)) or a rollover (ITA s. 85(2.1)) can leave the paid-up capital
  below it. Its dividends and purchases of its shares mustn't leave its assets short of it (under its corporations
  statute's solvency tests); a redemption takes the redeemed shares' part of it, and a freeze moves the frozen shares'
  part to the frozen class. Empty: the paid-up capital.
- `Corporation.ShareClass.Preferred.statedCapital`: the class's stated capital account, from the balance sheet or the
  share register (its corporations statute keeps one for each class), where it isn't the paid-up capital: a sale of
  shares to a corporation you control (ITA s. 84.1(1)(a)) or a rollover (ITA s. 85(2.1)) can leave the paid-up capital
  below it. Its dividends and purchases of its shares mustn't leave its assets short of it (under its corporations
  statute's solvency tests); a redemption takes the redeemed shares' part of it, and a freeze moves the frozen shares'
  part to the frozen class. Empty: the paid-up capital.
- `Corporation.ShareClass.Preferred.redemptionValue`: what its shares are redeemable for, fixed at a freeze or a
  rollover; the rest of the corporation's value is the other classes'; empty, they share in the rest like the others.
- `Corporation.ShareClass.Preferred.nonVoting`: its shares carry no vote (ITA s. 256(1.1)(b)); their value still counts.
- `Corporation.ShareClass.Preferred.specifiedClassTerms`: its terms as s. 256(1.1) reads them, given only for a class
  that may be a specified class; left out, it isn't one.
- `Corporation.SpecifiedClassTerms.convertibleOrExchangeable`: the shares can be converted or exchanged (s.
  256(1.1)(a)).
- `Corporation.SpecifiedClassTerms.fixedDividend`: each dividend is a fixed amount or a fixed percentage of what the
  shares were issued for (s. 256(1.1)(c)).
- `Corporation.SpecifiedClassTerms.maximumDividendRate`: the most the yearly rate of the dividend can be in any event,
  as a share of what the shares were issued for (s. 256(1.1)(d)).
- `Corporation.SpecifiedClassTerms.issueDate`: the day the shares were issued, whose prescribed rate caps the dividend's
  (from 2006).
- `Corporation.SpecifiedClassTerms.considerationFairMarketValue`: the fair market value of what all the shares were
  issued for (s. 256(1.1)(c) to (e)).
- `Corporation.ClassDividend.shareClassId`: the class the dividend is declared on.
- `Corporation.ClassDividend.type`: whether it is paid as a non-eligible, eligible or capital dividend.
- `Corporation.ClassDividend.frequency`: how often it is paid.
- `Corporation.Holding.shareClassId`: the class of shares held.
- `Corporation.Holding.shares`: the number of shares held.
- `Corporation.Holding.adjustedCostBase`: the holder's adjusted cost base; what is taxed at death is their value over
  it.
- `Corporation.Holding.ownedSince`: the day the holder acquired the shares (the latest, if acquired on several), on or
  before the start date: dividends on them are left out of a loss on them only on shares owned throughout the
  {source "ITA s. 112(3.01)(b)": 365 days} before it. Empty: the start date.
- `Corporation.Holding.passesBy`: how the shares pass at the holder's death (default SECONDARY_WILL, outside the
  probated estate).
- `Corporation.Shareholder.holderId`: the person, dependant, trust or corporation holding the shares. A person who dies
  before the plan's last year with no heir to their shares (no spouse taking them under the will) leaves them to an
  estate that winds the corporation up the day after the year of the death, which it can do only holding every share: a
  corporation they hold with others (or with the shares of a freeze made by the death) is refused, as is anything the
  plan has a corporation so wound up do from that day (a policy it takes out, its closing, a freeze, a transfer, a loan,
  a salary or dividend it pays: end it before). From then you pay what it paid of your expenses, a loan it made you is
  repaid on its last day, and a claim on a policy payable to it is paid to the policy's owner instead (the insurance
  law's rule for a beneficiary no longer there).
- `Corporation.Shareholder.holdings`: the shares of each class they hold. Where no shareholder lists any, each is taken
  to hold one voting share: two shareholders hold half the votes each, so a salary the corporation pays either is exempt
  from EI (more than {source "Employment Insurance Act s. 5(2)(b)": 40%} of the voting shares); enter the holdings where
  they differ.
- `Corporation.Holding.sharesElectedOutOfSpousalRollover`: of the holder's shares of the class at their death, how many
  the legal representative elects on the final return to have taxed at their value instead of rolled to the spouse at
  cost (ITA s. 70(6.2)); where a freeze in effect at the death exchanged them, of its frozen shares. Empty: none.
