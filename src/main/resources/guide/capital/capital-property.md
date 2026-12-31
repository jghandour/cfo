---
title: "Capital property losses"
order: 1
operations:
  - capital-property
  - capital-property-years
---

No page yet; the plan works these out for its people, corporations and trusts, and the API and the assistant's tool take
them on their own. A loss on a sale isn't allowed where the seller or a person affiliated with them buys the same
property in the 30 days before or after and still owns it 30 days after: a person's is a superficial loss, added to the
cost of what they bought back (Income Tax Act s. 54, 40(2)(g)(i), 53(1)(f)); a corporation's or a trust's is suspended
until neither it nor an affiliated person has owned the property for 30 days, or a corporation winds up (s. 40(3.3),
(3.4)). Each owner's year comes on its form: a person's T1 Schedule 3, a corporation's T2 Schedule 6, a trust's T3
Schedule 1.

### People, corporations and trusts

Whose property it is; each account's owner one of them, a trust (a family, alter ego or joint partner trust) with each
year's majority-interest beneficiaries and contributors, which affiliate it with them and with other trusts (s.
251.1(1)(g), (h)). A registered account (an RRSP, a RRIF, a LIF, a TFSA) is its plan's: a purchase in it counts as an
affiliated person's, but its own sales lose nothing and what it buys takes no superficial loss into a cost.

### Holdings and trades

What each account held of each security at the end of a day, as its statement shows (the first its opening), and each
acquisition and disposition in order, a disposition with its proceeds, adjusted cost base and outlays as the owner's
records give them (Schedule 3's columns, Schedule 6's lines). The same security in every account is the same property.

A sale of shares at a loss gives the dividends the owner received on them, which come off the loss first (s. 112(3)): a
person's capital dividends, no more than the loss less their taxable dividends; a corporation's taxable dividends
deductible under s. 112, capital dividends and life insurance capital dividends. A dividend is left out where it was
received when the owner, with those it doesn't deal with at arm's length, held
{source "Income Tax Act s. 112(3.01)(a)": 5%} or less of each class of the payer, and the shares were held for the 365
days before the sale (s. 112(3.01)). A trust's loss takes s. 112(3.2) instead (or (3.3) for shares it reacquired at a s.
104(4) day): its capital dividends past the taxable dividends it kept or designated to people, and the dividends it
designated to a corporation, partnership or trust, but those held 365 days with
{source "Income Tax Act s. 112(3.32)(a)": 5%} or less owned (s. 112(3.31), (3.32)). The loss left is the one tested for
a superficial or suspended loss.

### Affiliations

Each year's spouses and who holds the voting shares of each corporation; who controls it, a person or a group together,
directly or through a corporation they control, is worked out from them (s. 251.1).

### Windings-up and suspended losses

When a corporation's winding-up begins, which realizes its suspended losses, unless it's wound up into a parent (s.
88(1)), which takes its accounts and its suspended losses; and the losses suspended before the first trade.

Not covered: what capital property's loss rules ask that a household's people, corporations and trusts never meet
(rights to acquire, partnerships, exchanged or redeemed shares, depreciable property, control in fact).

## Fields

- `CapitalPropertyRequest.Acquisition.units`: How many units were bought; the same security in every account is one
  property (a debtor's bonds and notes by s. 248(12)).
- `CapitalPropertyRequest.Disposition.units`: How many units were sold; they are tested for a superficial or suspended
  loss against the acquisitions around the sale.
- `CapitalPropertyRequest.Holding.units`: The units the account held of the security at the end of the day, as its
  statement shows; the first holding is the opening one.
- `CapitalPropertyRequest.Owned.units`: The units of the acquisition the account still holds, by its lowest balance
  since.
- `CapitalPropertyRequest.SuspendedLoss.units`: The units disposed of that had a substitute, each realized on its own;
  left out, the loss is realized whole, once none of what was held before the first trade is held.
- `CapitalPropertyRequest.Unrealized.units`: Of the units disposed of that had a substitute, those not yet realized.
- `CapitalPropertyRequest.Acquisition.date`: The day the units were bought; a day's trades are in the order given.
- `CapitalPropertyRequest.Disposition.date`: The day of the sale; a day's trades are in the order given.
- `CapitalPropertyRequest.Holding.date`: The day whose end the holding is at.
- `CapitalPropertyRequest.Owned.acquiredOn`: The day the units were acquired.
- `CapitalPropertyRequest.Person.dateOfDeath`: The date of death on the T1 final return: from then no one is affiliated
  with the person and they own nothing, their capital property disposed of immediately before the death and acquired at
  it by whoever takes it (s. 70(5)); read at the day's end, after its trades. Left out, alive.
- `CapitalPropertyRequest.SuspendedLoss.disposedOn`: The day the property was disposed of at the suspended loss.
- `CapitalPropertyRequest.Unrealized.through`: The day whose end the loss's state is given at: only a 30-day period
  beginning after it is tested.
- `CapitalPropertyRequest.WindingUp.date`: The day the corporation's winding-up begins (s. 40(3.4)(b)(v)(B)); it
  realizes the corporation's suspended losses unless its shares immediately before make another corporation its parent
  under s. 88(1).
- `CapitalPropertyRequest.WindingUp.shareClasses`: Each class of the corporation's shares immediately before the
  winding-up, with its issued shares, for s. 88(1). Empty: no parent, so s. 40(3.4)(b)(v)(B) realizes its suspended
  losses.
- `CapitalPropertyRequest.WindingUp.shareholders`: Who held shares of the corporation's classes immediately before the
  winding-up (s. 88(1)); shares no listed holder holds are taken as held at arm's length.
- `CapitalPropertyRequest.WindingUp.notAtArmsLength`: For each corporate shareholder, the persons it did not deal with
  at arm's length immediately before the winding-up (s. 251(1)), for s. 88(1)'s arm's-length test on the other shares.
- `CapitalPropertyRequest.NotAtArmsLength.personIds`: The people, corporations or trusts of the request that did not
  deal at arm's length with the corporate shareholder immediately before the winding-up (s. 251(1)).
- `CapitalPropertyRequest.affiliatedOwnersOn`: The days at whose end each suspended loss's affiliated owners are given
  (the response's affiliatedOwners), as on each of statesOn: who owns what is a fact of the day's holdings, known with
  its trades.
- `CapitalPropertyRequest.lossesWorkedOutThrough`: The day an earlier request worked the losses out to, its suspended
  losses as it left them: a disposition on or before it only moves units. Left out, none.
- `CapitalPropertyRequest.statesOn`: The days at whose end each suspended loss's state is given (the response's states),
  to be the next request's opening; none is later than 30 days before thirtyDayPeriodsEndingBy.
- `CapitalPropertyRequest.thirtyDayPeriodsEndingBy`: The last day the trades given are known to: only a 30-day period
  ending on or before it is tested for realizing a suspended loss (s. 40(3.4)(b)(i)). Left out, the trades given are all
  there are and every period is tested.
- `CapitalPropertyRequest.Account.registered`: Whether the account is a registered plan's (an RRSP, a RRIF, a LIF or a
  TFSA): its purchases count as an affiliated person's, but its own sales lose nothing.
- `CapitalPropertyRequest.Disposition.dividendsReceived`: The dividends the owner received on the shares sold, each with
  its kind, amount and facts; s. 112(3) takes them off a loss on them before the superficial and suspended loss rules.
  Only on a share, and not a registered plan's; a trust's take s. 112(3.2) or (3.3).
- `CapitalPropertyRequest.DividendReceived.kind`: A taxable dividend, a capital dividend (s. 83(2) elected, not deemed
  taxable by s. 83(2.1)) or a life insurance capital dividend (a corporation's alone counts).
- `CapitalPropertyRequest.DividendReceived.amount`: The dividend received on the shares sold, as the owner's records
  give it.
- `CapitalPropertyRequest.DividendReceived.deductibleUnderSection112`: A corporation's taxable dividend: the part of it
  deducted under s. 112 on its T2 (Schedule 3), which s. 112(3)(b) counts. Left out, all of it.
- `CapitalPropertyRequest.DividendReceived.receivedUnderSubsection84_3`: Whether it was received on a redemption,
  acquisition or cancellation of the shares (s. 84(3)): a corporation's such dividend can be left out only if paid by
  another private corporation (s. 112(6.1)).
- `CapitalPropertyRequest.DividendReceived.ownedSince`: The day the owner acquired the shares the dividend was received
  on (the latest, bought on several days): it is left out only if they were held throughout the 365 days that ended
  immediately before the sale (s. 112(3.01)(b)). Left out, not established, so it counts.
- `CapitalPropertyRequest.DividendReceived.paidByAPrivateCorporation`: Whether a corporation's s. 84(3) dividend,
  received while it was a private corporation, was paid by another private corporation (s. 112(6.1)(b)(ii)). A
  corporation's alone: refused on a trust's.
- `CapitalPropertyRequest.DividendReceived.designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation`: A trust's
  s. 84(3) dividend designated to a beneficiary that was a private corporation when it received it, paid by another
  private corporation: a qualified dividend (s. 112(6.1)(b)(iii)(B)(II)). Designated to another trust or a partnership,
  it's the fields below that say whether it's qualified, never the payer alone.
- `CapitalPropertyRequest.DividendReceived.designatedToACorporationPartnershipOrTrust`: A trust's taxable dividend (s.
  104(19)) or life insurance capital dividend (s. 104(20)) designated to a beneficiary that is a corporation,
  partnership or trust: s. 112(3.2)(b) takes it off the trust's loss. Left out, kept or designated to a person. A
  capital dividend is never given so: its s. 104(20) designation takes nothing off, and changes only whose test of the
  shares owned applies (`fivePercentOrLessOfEachClassOwned`).
- `CapitalPropertyRequest.DividendReceived.receivedByAnIndividual`: A trust's dividend designated to a partnership or
  trust that an individual received in the end: s. 112(3.32) leaves it out.
- `CapitalPropertyRequest.DividendReceived.lessThanFivePercentOfEachClassOwned`: A trust's designated to a corporation,
  partnership or trust: whether the trust, the beneficiary and those it doesn't deal with at arm's length owned less
  than {source "Income Tax Act s. 112(3.2)(a)(ii)(C)": 5%} of each class of the payer (s. 112(3.2)(a)(ii)(C)); yes also
  establishes {source "Income Tax Act s. 112(3.32)(a)": 5%} or less for s. 112(3.32)(a), which names the same persons.
- `CapitalPropertyRequest.DividendReceived.designatedToATrustThatDoesNotDesignateIt`: A trust's s. 84(3) dividend
  designated to another trust that doesn't designate it in its turn: a qualified dividend (s. 112(6.1)(b)(iii)(B)(III)).
- `CapitalPropertyRequest.DividendReceived.designatedToAPartnershipWhoseMembersQualify`: A trust's s. 84(3) dividend
  designated to a partnership all of whose members were individuals, private corporations of a private payer or trusts
  that don't designate it: a qualified dividend (s. 112(6.1)(b)(iii)(B)(IV)).
- `CapitalPropertyRequest.Trust.graduatedRateEstate`: Whether the trust is the individual's graduated rate estate (the
  T3's type of trust), whose shares acquired at the death may take s. 112(3.2)(a)(iii).
- `CapitalPropertyRequest.Disposition.capitalGainAtDeath`: A graduated rate estate's shares acquired as a consequence of
  the death, sold in its first three taxation years: the individual's capital gain on them immediately before the death
  (nil for a loss). Half the lesser of the loss and it comes off s. 112(3.2)(a). Left out, nothing.
- `CapitalPropertyRequest.Disposition.deemedDispositionGain`: A trust's shares it reacquired at a s. 104(4) day: its
  capital gain on them that day (nil for a loss). Given, s. 112(3.3) applies in place of (3.2), the dividends given
  those received after the day.
- `CapitalPropertyRequest.DividendReceived.fivePercentOrLessOfEachClassOwned`: Whether, when it was received, the owner
  and the persons it didn't deal with at arm's length (s. 251(1)) owned in total
  {source "Income Tax Act s. 112(3.01)(a)": 5%} or less of the issued shares of each class of the payer (s.
  112(3.01)(a)); a trust's designated one, the trust, the beneficiary and the beneficiary's (s. 112(3.31), (3.32)). Left
  out, not established.
- `CapitalPropertyRequest.Disposition.atDeath`: Whether the disposition is deemed by s. 70 at a person's death, or by s.
  104(4) for a trust: never a superficial loss nor a suspended one (s. 54, s. 40(3.3)(a)).
- `CapitalPropertyRequest.Owned.substituted`: Whether the units were acquired in the disposition's period (held before
  the first trade, for a loss carried in): the substituted property of s. 40(3.4)(b)(i)(A).
- `CapitalPropertyRequest.Property.type`: What the security is, for the form section its dispositions go in: a share, a
  mutual fund unit or a bond (T1 Schedule 3's and T2 Schedule 6's sections).
- `CapitalPropertyRequest.YearAffiliations.year`: The year the facts hold all year, but for a person's death; a year not
  given takes the nearest earlier one's.
- `CapitalPropertyRequest.Acquisition.security`: The security as the statements name it; the same security in every
  account is the same property.
- `CapitalPropertyRequest.DeemedGain.security`: The security whose cost base the return of capital took below nil, as
  the statements name it.
- `CapitalPropertyRequest.Disposition.security`: The security sold, as the statements name it; the same security in
  every account is the same property.
- `CapitalPropertyRequest.Holding.security`: The security held, as the statements name it.
- `CapitalPropertyRequest.Property.security`: The security whose kind this gives, as the statements name it; a security
  not listed is reported as shares.
- `CapitalPropertyRequest.SuspendedLoss.security`: The security disposed of at the loss, as the statements name it.
- `CapitalPropertyRequest.Account.ownerId`: Whose the account is: a person, a corporation or a trust of the request; a
  registered plan's, its plan's trust's, the owner its majority-interest beneficiary and only contributor.
- `CapitalPropertyRequest.SuspendedLoss.transferorId`: The corporation or trust of the request whose loss it is (s.
  40(3.3)(a)'s transferor).
- `CapitalPropertyRequest.Corporation.taxYearEnd`: The month and day (`--MM-dd`) each of the corporation's taxation
  years ends (T2 line 061, s. 249(1)(a)), used to group its T2 Schedule 6 rows; left out, December 31.
- `CapitalPropertyRequest.TrustBeneficiaries.trustId`: The trust of the request whose beneficiaries and contributors
  these are.
