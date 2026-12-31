---
title: "Accounts"
order: 10
operations:
  - investment-summary
---

### Balance and return

The market value from the latest statement, and the yearly return after fees (empty: the plan's for the account's type,
under [Assumptions](../planning/assumptions.md)).

### Cash flow and minimum balance

Pay, benefits, refunds and payments that name no account go through the account marked *Cash flow* (else the first
chequing account, else the first savings account; a corporation's the same), and it's drawn first when another runs
short; a plan with no cash account gets an empty chequing account, with a warning. A chequing or savings account can
keep a *minimum balance* (in start-date dollars, grown with inflation), like an emergency fund: it's spent only when
nothing else can pay.

### Slips before the start {#slips-before-start}

When the plan starts after January 1, what an account (yours or a corporation's) earned earlier that year, as the year's
slips have it so far: a chequing or savings account's *interest before the start* (its T5's box 13), and a
non-registered account's T5 boxes (13 interest, 24 eligible and 10 other dividends, 15 foreign income and 16 the foreign
tax paid on it, 18 capital gains dividends) and T3 boxes (21 capital gains, 49 eligible and 23 other dividends, 26 other
income, 25 foreign non-business income and 34 the tax paid on it). The first year's return takes them, a joint account's
split as its income is; they move no money (the balances you enter already hold them). Empty: what the account's opening
balance and holdings earn for those days as its yields (a cash account's rate) give them, with no sale and no growth
realized, so give the slips where you have them. A plan starting January 1 has none.

### Non-registered: cost base and holdings

The *cost base* (ACB) is usually the statement's *book value*; empty means no gain yet. An account can list its
*holdings* (a fund, a GIC), each with its value, cost base, return and the parts of its return paid out each year:
interest, foreign income (before the foreign tax withheld, entered beside it: the return is before that tax too, and it
comes out of the holding), eligible and non-eligible dividends, capital gains and return of capital. A fund's annual tax
breakdown gives each per unit: divide by the unit price. Those are taxed every year; the rest of the return is a gain
taxed when sold. Without holdings, the account is one holding, its payouts under *Yields*. A summary account may also
hold a separate *cash balance* (with its own *cash interest rate*, defaulting to zero), grown at its own interest rate,
unaffected by market shocks, and drawn first on withdrawals. *Distributions* are reinvested (`REINVEST`), moved to the
account's cash holding (*To cash* / `TO_CASH`, adding a zero-rate cash holding when none is listed), or paid to the
cash-flow account (`PAY_OUT`). A holding's *Security* (its ticker) makes it the same property as that security in the
owner's other accounts, their share of a joint account's among them: their cost base is averaged over all of them on
each sale, as CRA has it (a registered plan's stay its own). A loss selling it is denied (a superficial loss) as far as
the owner or their spouse buys it, in any of their accounts, in the 30 days before or after; bought in a TFSA or RRSP,
the denied loss is lost. A holding's *Kind* (`type` in the plan's file: a share of a corporation, a unit of a mutual
fund trust, a corporation's debt, a financial institution's long-term debt, a government's debt, or cash) says which
section of T1 Schedule 3, and which part of a corporation's T2 Schedule 6, a sale of it goes on; left out, it's reported
as shares. A `CASH` holding earns interest at its `annualReturnRate` (defaulting to zero when left empty), stays immune
to market shocks, has no capital gain or loss (its cost base equals its value), and carries no security ticker or
yields.

### Selling and realizing gains

*Buy and sell* says what a deposit buys and a sale takes when an account lists more than one holding: all of them by
value (the default); a sale one holding at a time by its gain per dollar, least gain first (least tax now) or most gain
first (both drawing cash holdings first before selling any security); or *toward target shares*, each holding's *Target*
(a column of the holdings, the shares adding up to the whole; a holding left empty gets none): a deposit buys the
holdings below their target and a sale takes from those above, so the mix moves back toward the targets without selling
just to rebalance. With *Rebalance* each December 31, the holdings are also traded back to their targets that day:
what's above sold, what's below bought. In a TFSA or an RRSP that costs nothing; in a non-registered account or a
corporation's, the sales realize gains taxed that year (a loss harvested the same day can offset them), shown as
*Rebalancing* in the account's results. *Realize gains / yr* sells and buys back each December to realize that much
gain, e.g. in low-income years before CPP and OAS, so less is left to tax later or at death; *Realize from* and *until*
limit the years. Whether that pays depends on the years ahead, so leave it empty and let Optimize search it (the wand);
set it to fix a strategy you've chosen.

### Harvesting capital losses

On by default (*Harvest capital losses*, on Strategy): each December 31 a non-registered holding worth less than it cost
is sold and the money moved to a similar fund, so the loss offsets the year's capital gains, your own or a
corporation's. Only as much as the gains: a loss nothing uses that year is worth no more realized, and left unrealized
it can still come off any income at death. The plan assumes the switch is to a fund that isn't the same property: buying
the same one back within 30 days makes it a superficial loss, which isn't allowed. In a later year, if the similar fund
is itself below its cost, it's sold and the money moved back to the holding's own security, long past that security's 30
days; not in a year the security's own units are harvested into the fund.

### Registered accounts

A TFSA, RRSP, RRIF, LIRA or LIF can hold in-account cash (via `SummaryHoldings.cashBalance` or a listed `CASH` holding)
and list holdings too, each growing at its own rate (nothing is taxed until withdrawn, so no cost base or yields). The
rules decide when one can be drawn: a group RRSP not before its owner retires, a LIRA not until it's a LIF, and a
spousal RRSP only while its withdrawals are free of attribution, unless Strategy's *Spousal RRSPs while attributed* says
otherwise. RRIF minimums are paid regardless.

### Spousal RRSP

The spouse who contributes, and their contributions in the last two calendar years (from RRSP receipts, e.g.
`2025:16000`): withdrawals are taxed to the contributor if they contributed that year or the two before, but not once
the contributor dies (from that year), nor a withdrawal made while the couple isn't together (before their union, or
from a separation's date).

### LIRA and LIF

Locked-in money from a former employer's pension. A LIRA becomes a LIF (55 at the earliest in Ontario, any age
federally, at the end of the year you turn 71 at the latest); when and how much to unlock to your RRSP (up to
{ref registered/locked-in/on.json:unlocking.oneTimeUnlock.share as=percent} in Ontario) are set on Strategy. A LIF pays
at least the RRIF minimum and at most a yearly maximum. *Small balance* unlocks everything on January 1 from 55 (in
Ontario 55 by that day, federally from the year you turn 55) once all the owner's locked-in money is small enough
(Ontario: under {ref registered/locked-in/on.json:unlocking.smallBalance.ympeShare as=percent} of the YMPE,
{ref cpp/{year}.json:ympe scale=0.4 as=dollars} in 2026; federal:
{ref registered/locked-in/federal.json:unlocking.smallBalance.ympeShare as=percent},
{ref cpp/{year}.json:ympe scale=0.5 as=dollars}); *From age* holds it off. In Ontario it moves to the RRSP you unlock
to, if any, untaxed (out of a LIF, after the year's minimum is paid to you); federally the law only pays it to you, so
it's taxable cash either way. *Shortened life expectancy from*: when a physician states that the owner's life expectancy
is shortened (in Ontario by an illness or physical disability, to less than two years; federally considerably, by a
mental or physical disability), the account is withdrawn as taxable cash each January 1 from that year: all of it, or
*Withdrawn a year* where the law lets part out (Ontario's does, the federal law doesn't), the lesser of that amount (in
the plan's start-date dollars, growing with prices) and what is left. *Unlock once non-resident*: once the owner has
ceased to reside in Canada (a period abroad they don't reside in, on their OAS) for
{ref registered/locked-in/on.json:unlocking.nonResidencyMonths} months, it is withdrawn as taxable cash each January 1,
all of it, or *Withdrawn a year* where the law lets part out (the federal law does, Ontario's doesn't); *Unlock from*
holds it off. Either is a withdrawal, not a move to an RRSP, taxed as a resident's (a non-resident's tax isn't
modelled).

### Co-owner and owner %

For joint chequing, savings and non-registered accounts: each owner's share of it, and of what's in it at the start
(each owner's own money). Income and gains on what one spouse puts in, in their spouse's share as in an account their
spouse holds alone, are taxed to the one who put it in, while they live together; income on that income is the owner's
own. An RESP may also name a joint subscriber (`coOwnerId`: a spouse, common-law partner, or former-spouse co-parent
under ITA s. 146.1(1)), passing outside the estate to the surviving joint subscriber at death.

### Spousal loans

A direct prescribed-rate loan from one spouse to the other (`spousalLoans`, in the plan's file; ITA s. 74.5(2)): entered
with the lender, the borrower, its date, its principal, the borrower's taxable account holding the lent funds, and its
`interestRate`. When the loan date is on or after `startDate`, the principal moves on that date; an earlier date enters
as an existing loan already invested in that account. When `interestRate` is at least CRA's prescribed rate on its date
({ref tax/prescribed-rates.json:rates[83].rate as=percent} in 2026) or an arm's-length commercial rate
(`interestAtArmsLength`), and simple daily interest is paid on December 31 each year (`interestPaid` true, within s.
74.5(2)(b)'s 30-day deadline), investment income and capital gains from the borrowed funds stay taxed to the borrowing
spouse, the lender includes the paid interest on line 12100 (s. 12(1)(c)), and the borrower deducts the portion of paid
interest attributable to borrowed principal still held in income-earning taxable accounts on line 22100 (s. 20(1)(c)(i);
moving funds into zero-yield cash, registered or exempt plans such as a TFSA or RRSP, spending, or trusts scales down or
ends deductibility while leaving lender inclusion unchanged). If interest is missed (`interestPaid` false, a year in
`missedInterestYears`, or the December 31 settlement falls short), income, gains, and deductible carrying charges
attribute back to the lender inside an attribution period, and every later year is permanently disqualified under s.
74.5(2)(c). Scheduled `repayments` reduce the outstanding principal on their dates.

### In-trust and registered accounts for dependants

A dependant may solely own a chequing, savings, non-registered, TFSA, FHSA or non-spousal RRSP account (no co-owner, and
never the household's cash-flow account). Dependant TFSAs and FHSAs accrue contribution room from the calendar year the
dependant turns 18 (ITA ss. 207.01(1), 146.6), and working dependants accrue RRSP room from earned income on their own
return (s. 146(1)), with their FHSA and RRSP deductions applied on their own return. Money transferred from parents into
a minor dependant's irrevocable account attributes its investment income (interest, dividends, foreign income, fund
capital gains distributions) back to the funder until the calendar year the dependant turns 18 (ITA s. 74.1(2)), while
capital gains on dispositions and reinvested second-generation income stay on the dependant's own return. Setting
*Revocable* (`revocable: true`, ITA s. 75(2)) attributes both income and capital gains to the funder even after age 18.
A *Child benefits* transfer moves received child benefits into a child's account funded by the child, exempt from minor
attribution (s. 122.61). Active minor or revocable in-trust accounts carry a non-calculating bare trust reporting
warning for tax years ending on or after December 31, 2026. Dependant-owned accounts stay outside the parents' estate
and probate and count in what goes to the heirs at the last death.

### Passes at death by

Under the primary will (probated), a secondary will, or outside the estate (a named beneficiary or a joint owner).
Empty: a registered plan, TFSA or FHSA passes to its surviving spouse if any, anything else under the primary will. An
RRSP, group RRSP, spousal RRSP, LIRA, LIF or FHSA may also name a `beneficiaryId` (another taxpayer or a child
dependant, or any dependant on an FHSA): a financially dependent child beneficiary of an RRSP or RRIF is taxed on their
own return (line 12900 or 13000, rolling over tax-free into an infirm child's own RRSP or RRIF under ITA s. 60(l) when
they have one), and an FHSA left to anyone other than a surviving spouse successor holder is taxed on the beneficiary's
return (line 12906) or on the estate's T3 return (ITA s. 146.6(14)). On a personal non-registered account, each
holding's `electedOutOfSpousalRolloverShare` lets the legal representative report that share of the deceased's units of
it at market value on the final return under ITA s. 70(6.2) instead of rolling them over at cost to the surviving
spouse, stepping the spouse's cost base on those units up to market value: each unit is a property of its own, so any
number of a security's units may be elected (1 elects them all).

## Fields

- `ChequingAccount.balance`: its balance on the start date.
- `ChequingAccount.annualReturnRate`: its nominal interest rate a year; empty, the plan's chequing return.
- `ChequingAccount.minimumBalance`: in start-date dollars: payments draw it only down to this, which is spent only when
  nothing else can pay; empty, none.
- `ChequingAccount.ownerShare`: the share of it its owner has where it has a co-owner (0 to 1; default 0.5).
- `ChequingAccount.cashFlowAccount`: where the owner's flows go when they name no account, and the cash drawn first; one
  per owner, and one is flagged when none is.
- `ChequingAccount.revocable`: for a dependant's in-trust account, held on s. 75(2) revocable conditions so income
  continues to attribute to the funder even after the dependant turns 18.
- `ChequingAccount.passesBy`: how it passes at its last owner's death; empty, the kind's default.
- `SavingsAccount.balance`: its balance on the start date.
- `SavingsAccount.annualReturnRate`: its nominal interest rate a year; empty, the plan's savings return.
- `SavingsAccount.minimumBalance`: in start-date dollars: payments draw it only down to this, which is spent only when
  nothing else can pay; empty, none.
- `SavingsAccount.ownerShare`: the share of it its owner has where it has a co-owner (0 to 1; default 0.5).
- `SavingsAccount.cashFlowAccount`: where the owner's flows go when they name no account, and the cash drawn first.
- `SavingsAccount.revocable`: for a dependant's in-trust account, held on s. 75(2) revocable conditions so income
  continues to attribute to the funder even after the dependant turns 18.
- `SavingsAccount.passesBy`: how it passes at its last owner's death; empty, the kind's default.
- `NonRegisteredAccount.ownerShare`: the share of it its owner has where it has a co-owner (0 to 1; default 0.5).
- `NonRegisteredAccount.distributions`: how its yearly distributions are handled: `REINVEST` (default, reinvested into
  the paying holding), `TO_CASH` (kept inside the account's cash holding, adding a zero-rate cash holding when none is
  listed), or `PAY_OUT` (paid to the cash-flow account).
- `NonRegisteredAccount.revocable`: for a dependant's in-trust account, held on s. 75(2) revocable conditions so both
  income and capital gains attribute to the funder even after the dependant turns 18.
- `NonRegisteredAccount.passesBy`: how it passes at its last owner's death; empty, the kind's default.
- `TfsaAccount.passesBy`: how it passes at its owner's death; empty, to its beneficiary, outside the estate.
- `FhsaAccount.passesBy`: how it passes at its owner's death; empty, to its successor holder or beneficiary, outside the
  estate.
- `FhsaAccount.openedYear`: calendar year the FHSA was opened (empty: the plan's start year or the owner's opening FHSA
  first-opened year).
- `RrspAccount.passesBy`: how it passes at its owner's death; empty, to its beneficiary, outside the estate.
- `GroupRrspAccount.passesBy`: how it passes at its owner's death; empty, to its beneficiary, outside the estate.
- `GroupRrspAccount.couldStopContributions`: most plans let members change what they put in, so left out, they could.
- `SpousalRrspAccount.passesBy`: how it passes at its annuitant's death; empty, to its beneficiary, outside the estate.
- `SpousalRrspAccount.priorContributions`: the contributor's contributions by calendar year (e.g. 2025: 16000):
  withdrawals are attributed to the contributor if contributions were made in the year of the withdrawal or the two
  years before.
- `LiraAccount.passesBy`: how it passes at its owner's death; empty, to its beneficiary, outside the estate.
- `LiraAccount.lockedInJurisdiction`: the jurisdiction whose pension law locks it in; it sets the unlocking and the
  LIF's limits.
- `LiraAccount.lockedInFund`: the kind of life income fund it becomes, as its jurisdiction's law names it (federally a
  life income fund or a restricted life income fund, only the latter with the one-time
  {ref registered/locked-in/federal.json:unlocking.oneTimeUnlock.share as=percent}); empty: the jurisdiction's one kind,
  and where it has more it must be given.
- `LifAccount.passesBy`: how it passes at its owner's death; empty, to its beneficiary, outside the estate.
- `LifAccount.lockedInJurisdiction`: the jurisdiction whose pension law locks it in; it sets the LIF's maximum.
- `LifAccount.lockedInFund`: the kind of life income fund it is, as its jurisdiction's law names it; empty: the
  jurisdiction's one kind, and where it has more it must be given.
- `ShareholderLoanAccount.balance`: what the corporation owes the shareholder on the start date, from its last balance
  sheet; never below zero.
- `ShareholderLoanAccount.passesBy`: how the shareholder's claim passes at their death; empty, the kind's default.
- `ShareholderLoanAccount.mainPurposeToBenefitDesignatedPerson`: a question of fact the plan takes as given; true makes
  the corporate attribution rule deem the shareholder interest at the prescribed rate on what is owed.
- `ShareholderLoanAccount.Repayment.Scheduled.afterMonths`: the months after the corporation's year end (its own:
  December 31 unless it gives another) it repays the credit of the taxation year ending then, at that month's end (0 to
  60; 0 is on it).
- `DueFromShareholderAccount.passesBy`: how the debt passes at the borrower's death; empty, the kind's default.
- `DueFromShareholderAccount.Advance.year`: the year it was lent: its date's, where it has one.
- `DueFromShareholderAccount.Advance.date`: the day it is lent, after the start, in its year; none where it is owed at
  the start.
- `RespAccount.family`: whether this is a family RESP (ITA s. 146.1(2)(j); required with multiple beneficiaries, cannot
  be combined with `specifiedPlan`). Each beneficiary must be connected by blood or adoption to each living subscriber
  and added before age 21; contributions stop once no living beneficiary is under 31.
- `RespAccount.eapDrawdown`: automatic year-end EAP drawdown policy for enrolled beneficiaries: `MANUAL` (default, draws
  only via explicit transfers or `schoolCost` expenses), `LOW_INCOME` (draws EAPs up to the student's low-tax room and
  statutory limit without refunding contributions), or `FULL_ROOM` (draws all available EAP room each enrolled year).
- `RespAccount.passesBy`: how the RESP passes at the subscriber's death (default: under the primary will, unless held by
  a surviving joint subscriber).
- `RespAccount.assistedContributionsBalance`: of the contributions in the plan, those a Canada Education Savings Grant
  was paid on (the promoter's statement); a refund of contributions with no beneficiary at school repays the grant in
  proportion to the assisted ones withdrawn, which go first. Empty: every contribution is taken as assisted.
- `RespAccount.eapCesgByBeneficiary`: the grant each beneficiary has already received in educational assistance
  payments, under any plan; toward the lifetime limit on it.
- `RespAccount.recentEapsByBeneficiary`: the educational assistance payments each beneficiary was paid in the year
  before the start, under any plan; they count toward the limit on a payment in the first 13 weeks of school.
- `RespAccount.contributionsBeforeYearOf16NotWithdrawnByBeneficiary`: for each beneficiary, the contributions made for
  them before the year they turn 16 and still in their plans (none taken back out). In the years they turn 16 and 17 a
  contribution earns a grant only where these reach {ref registered/resp.json:rules.age16And17MinCumulative as=dollars}
  (or four earlier years had {ref registered/resp.json:rules.age16And17MinAnnual as=dollars} each). Left out, their
  lifetime contributions; required for a beneficiary who turns 17 in the start year.
- `RespAccount.yearsWithMin100BeforeAge16ByBeneficiary`: for each beneficiary, the years before the year they turn 16 in
  which at least {ref registered/resp.json:rules.age16And17MinAnnual as=dollars} of that year's contributions was made
  and not taken back out. Left out, none; required for one who turns 16 or 17 in the start year with less than
  {ref registered/resp.json:rules.age16And17MinCumulative as=dollars} contributed before the year they turn 16, whose
  grant then turns on these years. A beneficiary's figures (each `...ByBeneficiary`) are theirs across all their plans:
  state each in one plan, or the same in every plan that states it.
- `RespAccount.excessContributionsByBeneficiary`: for each beneficiary, the plan's subscriber's excess contributions
  remaining at the end of the year before the start (last year's Form T1E-OVP, Part 3, December's lines 3 and 14), on
  which they pay a monthly tax until it is withdrawn. At most the beneficiary's lifetime contributions; it is the
  subscriber's across their plans for the beneficiary: state it in one of them, or the same in each. Left out, none.
- `RespAccount.assistedContributionsWithdrawnYear`: the last year before the start in which contributions that earned a
  grant were taken out of this plan while no beneficiary was eligible for an EAP (other than an excess of
  {ref registered/resp.json:rules.noGrantRepaymentExcessCap as=dollars} or less): no Additional CESG for its
  beneficiaries through the second year after it. Empty: none.
- `RespAccount.PaidEap.date`: the day it was paid.
- `RespAccount.PaidEap.amount`: what was paid (T4A box 042).
- `DueFromShareholderAccount.Advance.id`: what a repayment for it names it by; unique among the account's advances.
- `DueFromShareholderAccount.Advance.amount`: what was lent.
- `DueFromShareholderAccount.Advance.partOfASeries`: lent to replace an earlier repayment: paid, but adds nothing under
  s. 15(2) in CRA's view, and is a debt of its own for the interest benefit.
- `DueFromShareholderAccount.Repayment.date`: the day it is repaid.
- `DueFromShareholderAccount.Repayment.amount`: what is repaid.
- `DueFromShareholderAccount.Repayment.advanceId`: the advance it is for, where the facts show it (CRA Folio S3-F1-C1
  para. 1.81): it repays that one first, the rest the others oldest first; empty, the oldest first.
- `DueFromShareholderAccount.Repayment.setOffAgainst`: the dividend or salary of the borrower's, paid by this
  corporation on the repayment's day, that it is set off against: the income is paid and taxed in full, and the
  repayment comes out of the account it is paid into.
- `DueFromShareholderAccount.Repayment.partOfASeries`: paid, but it doesn't count within the one-year window nor is it
  deducted.
- `DueFromShareholderAccount.InterestPaid.year`: the year the interest is for.
- `DueFromShareholderAccount.InterestPaid.date`: the day it is paid; it reduces that year's benefit where paid by 30
  days after the year's end.
- `DueFromShareholderAccount.InterestPaid.amount`: the interest paid, from the borrower's chequing account into the
  corporation's cash, its interest income.
- `Investment.type`: what it is, as the forms ask: the section of Schedule 3 and part of Schedule 6 a sale of it goes
  on, and the investment allowance's class a corporation holding it has (`SHARE_OF_A_CORPORATION`,
  `UNIT_OF_A_MUTUAL_FUND_TRUST`, `DEBT_OF_A_CORPORATION`, `LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION`,
  `DEBT_OF_A_GOVERNMENT`), or `CASH` for legal tender held inside the account (earns interest at its own rate, immune to
  market shocks, with no capital gain or loss, security ticker, yields, or stop-loss history); empty, a share, in no
  allowance class.
- `Investment.security`: the security it is (a ticker or fund code): the owner's holdings of the same one, in the
  accounts they hold alone, are identical properties whose cost base is averaged on each sale; empty, its own.
- `Investment.moreThanFivePercentOfAClassOwned`: a share's: whether its owner, with those it doesn't deal with at arm's
  length, owns more than {source "Income Tax Act s. 112(3.01)(a)": 5%} of a class of the issuer's shares; then every
  dividend received on it comes off a loss on its sale (s. 112(3)), else only those on shares held for less than the 365
  days before the sale. Left out, not.
- `Investment.ownedSince`: a share's: the day its owner acquired the shares held on the start date (the latest, if
  bought on several days; on or before the start date), from the broker's records. A dividend on them counts against a
  loss on their sale unless they were held throughout the {source "Income Tax Act s. 112(3.01)(b)": 365} days before it
  (and no more than the share of each class above was owned). Left out, not established: the shares count as acquired on
  the start date.
- `Investment.taxableDividendsReceivedBefore`: a share's: the taxable dividends its owner received on the shares held on
  the start date, before the plan (the T5 slips' actual amounts, not grossed up, or a corporation's Schedule 3). A
  corporation's loss on their sale is less all of them; a person's only through the capital dividends below, which come
  off no more of the loss than is left after these (s. 112(3)). Left out, none.
- `Investment.capitalDividendsReceivedBefore`: a share's: the capital dividends (paid from the payer's capital dividend
  account under an s. 83(2) election) its owner received on the shares held on the start date, before the plan. They
  come off a loss on their sale, a person's and a corporation's (s. 112(3)). Left out, none. It, ownedSince,
  taxableDividendsReceivedBefore and moreThanFivePercentOfAClassOwned are a share's facts in an account that taxes its
  gains: refused on an investment of another `type` and in a registered plan (whose loss is no taxpayer's). In a trust's
  holdings, ownedSince and moreThanFivePercentOfAClassOwned (the trust's with its corporate beneficiaries' and their
  persons') are facts for the dividends it designates to a corporate beneficiary (s. 112(3.2)(b), left out where held
  {source "Income Tax Act s. 112(3.32)(b)": 365} days with no more than {source "Income Tax Act s. 112(3.32)(a)": 5%}
  owned, (3.32)), and its figures before the plan are the dividends it kept or paid out to people.
- `Investment.exactlyFivePercentOfAClassOwned`: a trust's share: whether the trust, its corporate beneficiaries and
  those they don't deal with at arm's length own exactly {source "Income Tax Act s. 112(3.2)(a)(ii)(C)": 5%} of a class
  of the issuer: not more, but not less, so the dividends it designated to a corporation don't count against its capital
  dividends (s. 112(3.2)(a)(ii)(C)). Left out, not. Never with moreThanFivePercentOfAClassOwned.
- `Investment.designatedToCorporationsPartnershipsOrTrustsBefore`: a trust's share: the taxable dividends it received on
  the shares held on the start date, before the plan, and designated to a corporation, partnership or trust (its T3
  slips' boxes 49 and 23 to such a beneficiary): they come off a loss on their sale (s. 112(3.2)(b)). Left out, none.
- `Investment.deemedDispositionGain`: a trust's share held on the start date that it reacquired at its last 21-year day
  before the plan: its capital gain on them that day (nil for a loss), from that year's T3 Schedule 1. A loss on them
  then takes s. 112(3.3), the dividends before the plan those since that day. Left out, not so reacquired; refused where
  the trust had no such day.
- `Investment.electedOutOfSpousalRolloverShare`: a personal non-registered account's: of the deceased's units of it at a
  death where they pass to the surviving spouse, the share (0 to 1) the legal representative elects on the final return
  not to roll over (ITA s. 70(6.2)): those units are deemed sold at market value, the gain or loss the deceased's, and
  the spouse's cost of them is that value; the rest roll over at the deceased's cost. A share of the units held at the
  death, since what's held then follows the plan's trades. Held jointly, a share of the deceased's units alone. Refused
  in a registered plan, a corporation's or a trust's holdings, and in a plan with no spouse. Left out, none.
- `Investment.balance`: its market value on the start date.
- `Investment.adjustedCostBase`: its adjusted cost base; empty, its balance, with no unrealized gain.
- `Investment.annualReturnRate`: its nominal return a year, net of fees and distributions included (for a `CASH`
  holding, its annual interest rate); empty, zero for `CASH`, else its account's assumed return.
- `SummaryHoldings.balance`: market value of the invested holdings on the start date (excluding `cashBalance`).
- `SummaryHoldings.cashBalance`: optional cash held inside the account alongside the summary investments, grown at
  `cashReturnRate`, unaffected by market shocks, drawn first on withdrawals, and credited with distributions when
  `distributions` is `TO_CASH`; empty, zero.
- `SummaryHoldings.cashReturnRate`: nominal annual interest rate earned on `cashBalance` (taxed as interest in a
  non-registered account, tax-sheltered in a registered account); empty, zero.
- `SummaryHoldings.adjustedCostBase`: its adjusted cost base; empty, the balance, with no unrealized gain.
- `SummaryHoldings.annualReturnRate`: its nominal return a year, net of fees; empty, the plan's assumed return for its
  account's type.
- `SummaryHoldings.investmentType`: what the invested holdings are, as an investment's `type` (excluding `CASH`; use
  `cashBalance` for in-account cash); empty, none of those.
- `SummaryHoldings.electedOutOfSpousalRolloverShare`: as an investment's: of the deceased's units at a death where they
  pass to the surviving spouse, the share elected out of the spousal rollover (ITA s. 70(6.2)); left out, none.
- `TargetWeightsTrading.rebalance`: whether December 31 also trades the holdings back to their target weights (yearly),
  or only purchases and sales do.
- `TargetWeightsTrading.Weight.investmentId`: the investment the weight is for.
- `TargetWeightsTrading.Weight.share`: its target share of the holdings' value (0 to 1); an investment without a weight
  is weighted 0: sold first, never bought.
- `Yields.returnOfCapitalRate`: the share of its value a year it pays as return of capital: not taxed, it lowers the
  cost base when paid out; empty, zero.
- `SpousalLoan.date`: the day the loan was made (or earlier than `startDate` for a pre-start loan), fixing the
  prescribed rate in effect.
- `SpousalLoan.amount`: principal lent on that date (or still owed on `startDate` for a pre-start loan).
- `SpousalLoan.interestRate`: simple annual interest rate charged on the loan.
- `SpousalLoan.interestAtArmsLength`: whether the rate was an arm's-length commercial rate when the loan was made.
- `SpousalLoan.interestPaid`: whether each year's interest is paid on time; false permanently disqualifies the loan from
  the start.
- `SpousalLoan.missedInterestYears`: specific years (including pre-start years) in which interest was missed,
  permanently disqualifying that year and every later year.
- `SpousalLoan.Repayment.date`: the day a scheduled principal repayment is made.
- `SpousalLoan.Repayment.amount`: principal repaid on that day, capped at the balance then owed.
