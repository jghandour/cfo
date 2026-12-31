---
title: "RRIF and LIF limits"
order: 9
operations:
  - personal-registered-withdrawal-limits
  - personal-registered-withdrawal-limits-years
  - personal-registered-withdrawal-limits-jurisdictions
---

The RRIF and LIF limits calculator (the `personal-registered-withdrawal-limits` tool and
`/api/v1/personal/registered/withdrawal-limits`) gives a fund's minimum withdrawal for a year (its January 1 balance
times a rate by age; none in the year it's set up; on the spouse's age if elected) and a LIF's maximum, set by the
pension law it falls under (in Ontario at least its earnings last year, a loss below zero, from its second year, and in
the year after it was set up (*Year set up*) from another LIF or a locked-in retirement income fund that fund's earnings
with its own: *Transferring fund's earnings*). In the year a LIF is set up its maximum is cut to the months it holds
money, and money from another fund lowers it: under federal rules nothing out of the part it was set up with that had
been in another fund of its own kind of yours earlier that year (*Set up from another LIF*); under Ontario's nothing out
of the fund in a year any comes in from another LIF or LRIF, whoever held it (*From another LIF this year*, set up with
it or moved in later, or *Set up from another LIF*). From the year a federal LIF's owner turns 90 its maximum is the
whole fund as it stands when each payment is made, and if the LIF is set up in that year or later, that share of it the
months left give (less the part from another LIF). A maximum below the minimum gives way to it: the minimum is always
paid. The minimum's rates are the Income Tax Regulations' (s. 7308) for 2015 and later years (an earlier year is
refused, and 2020's minimum is {ref registered/rrif-minimum-rates.json:adjustedYears.2020 as=percent} of them): a
*Qualifying fund*, one that has taken nothing since 1992 but from another such fund (set up before 1993, or later wholly
from one), takes the formula's rate at 71 too; withdrawals over the minimum have tax withheld.

*Kind of fund*: federal law tells a life income fund (Pension Benefits Standards Regulations s. 20.1) from a restricted
life income fund (s. 20.3); only the restricted one lets
{ref registered/locked-in/federal.json:unlocking.oneTimeUnlock.share as=percent} move out within 60 days of its set-up,
so a federal fund's kind must be given with the unlocking questions. Ontario's LIF has one kind, and its one-time
{ref registered/locked-in/on.json:unlocking.oneTimeUnlock.share as=percent} is denied a transfer that came from another
LIF or LRIF unless it came under a family law order, a family arbitration award or a domestic contract (*From another
LIF under family law*), a transfer from a variable benefit account (*From a variable benefit account*), and a transfer
its regulation requires to be into a life income fund.

Not covered: a locked-in plan under another province's pension law, and a LIF's year before the first this has the
maximum tables for (the error names it).

## Fields

- `WithdrawalLimitsRequest.Rrif.year`: the calendar year; the current year when empty.
- `WithdrawalLimitsRequest.Lif.year`: the calendar year; the current year when empty.
- `WithdrawalLimitsRequest.Rrif.age`: the owner's age on January 1 of the year; the prescribed factor for the minimum is
  read at it.
- `WithdrawalLimitsRequest.Lif.age`: the owner's age on January 1 of the year; the prescribed factor for the minimum is
  read at it.
- `WithdrawalLimitsRequest.Rrif.spouseAge`: the spouse's age on January 1, where the minimum is elected on it (the
  younger spouse's, usually); empty: the owner's.
- `WithdrawalLimitsRequest.Lif.spouseAge`: the spouse's age on January 1, where the minimum is elected on it (the
  younger spouse's, usually); empty: the owner's.
- `WithdrawalLimitsRequest.Rrif.balance`: the fund's balance on January 1 (in the year the fund is set up, what it was
  set up with).
- `WithdrawalLimitsRequest.Lif.balance`: the fund's balance on January 1 (in the year the fund is set up, what it was
  set up with).
- `WithdrawalLimitsRequest.Lif.ageAtYearEnd`: the owner's age on December 31 (January 1's, or one more): the annuity
  runs to the year they reach 90.
- `WithdrawalLimitsRequest.Lif.jurisdiction`: the locked-in jurisdiction whose legislation limits the LIF's withdrawals;
  the default jurisdiction when empty.
- `WithdrawalLimitsRequest.Lif.fund`: the kind of life income fund, as its jurisdiction's legislation names it (the
  jurisdictions offered list each one's); empty: the jurisdiction's one kind; where it has more, given with the
  unlocking questions or money from another LIF at set-up.
- `WithdrawalLimitsRequest.Lif.yearEstablished`: the year the fund was set up, where known: a transferring fund's
  earnings count only in the year after, where its pension law counts them; given with firstYear, they agree.
- `WithdrawalLimitsRequest.Lif.fromAnotherLif`: what came into the fund this year, set up with it or moved in later,
  from another fund its pension law names. Ontario: money "transferred directly or indirectly from another life income
  fund or a locked-in retirement income fund", whoever held it. Federal law reads only what the fund was set up with
  (*Set up from another LIF*), so this one isn't read for a federal fund.
- `WithdrawalLimitsRequest.Lif.fromAnotherLifAtSetUp`: in the year the fund is set up, the part of what it was set up
  with that came from another fund its pension law names, for the fund's kind. Federal, a life income fund: what "had
  been held in another life income fund of the holder earlier in the calendar year" (Pension Benefits Standards
  Regulations s. 20.1(1)(f)); a restricted life income fund: what had been held "in another restricted life income fund
  of the holder" earlier that year (s. 20.3(1)(g)). So money moved from your life income fund into a new restricted one
  isn't counted, nor money that was someone else's (a spouse's on death or breakdown). Ontario: as *From another LIF
  this year*, the part of what it was set up with that came directly or indirectly from another LIF or LRIF, whoever
  held it.
- `WithdrawalLimitsRequest.Lif.firstYearMonths`: in the year the fund is set up, the months from then to December 31, a
  part month counting as one; its maximum is prorated by them. 12 when empty.
- `WithdrawalLimitsRequest.Unlocking.birthDate`: the owner's birth date: the age the small-balance test reads is theirs
  on the application date (or in its year).
- `WithdrawalLimitsRequest.Lif.unlocking`: asked for, the response says how the pension law lets money out of the
  account on the day the application is signed (the account may be a LIRA about to become the LIF, with this balance);
  left out, it isn't worked out.
- `WithdrawalLimitsRequest.Unlocking.applicationDate`: the day the owner signs the application to unlock, in the year.
- `WithdrawalLimitsRequest.Unlocking.shortenedLifeExpectancyStated`: a physician licensed in Canada states that the
  owner has an illness or physical disability likely to shorten their life expectancy, as the pension law has it.
- `WithdrawalLimitsRequest.Unlocking.departureFromCanada`: the day the owner left Canada, when they are a non-resident
  of it on the application date.
- `WithdrawalLimitsRequest.Unlocking.lockedInTotal`: what all the owner's locked-in accounts under the pension law hold
  together (this one and the others); the small-balance test is on it, and isn't worked out without it.
- `WithdrawalLimitsRequest.Unlocking.transferredInDate`: the day the assets were transferred into the fund; the one-time
  unlock is only for an application within the pension law's days after it. Empty: no one-time unlock.
- `WithdrawalLimitsRequest.Unlocking.transferredIn`: the total market value of the assets transferred in, on that day,
  where the one-time unlock is a share of it. Empty in the year the fund is set up: the balance; in a later year it must
  be given.
- `WithdrawalLimitsRequest.Unlocking.fundsInFund`: what the fund holds on the application date, where the one-time
  unlock is a share of that. Empty in the year the fund is set up: the balance; in a later year it must be given.
- `WithdrawalLimitsRequest.Unlocking.oneTimeUnlocked`: what was already withdrawn or transferred out under the one-time
  unlock for that transfer in; where the share is of the transfer, given with its value.
- `WithdrawalLimitsRequest.Unlocking.transferredInFromAnotherLif`: the assets of that transfer came from another life
  income fund or a locked-in retirement income fund; where the pension law then denies the one-time unlock of them.
- `WithdrawalLimitsRequest.Unlocking.fromAnotherLifUnderFamilyLaw`: that transfer from another fund was made under a
  family law order, a family arbitration award or a domestic contract; where the pension law then allows the unlock
  after all.
- `WithdrawalLimitsRequest.Unlocking.fromVariableBenefitAccount`: the assets came from a variable benefit account; where
  the pension law then denies the one-time unlock.
- `WithdrawalLimitsRequest.Unlocking.fromTransferRequiredIntoLifeIncomeFund`: the assets came by a transfer the pension
  law requires to be into a life income fund alone, not into one of several arrangements it names; where it then denies
  the one-time unlock.
- `WithdrawalLimitsRequest.Unlocking.earliestPensionDate`: the earliest date the former member could receive a pension
  under a plan the money came from, where the pension law starts a LIF's payments from it; empty: its age stands in.
- `WithdrawalLimitsRequest.Unlocking.wages`: the wages the YMPE follows past its published years, for the small-balance
  test; empty: the latest published amount stands.
