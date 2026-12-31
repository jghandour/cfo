---
title: "Corporate tax"
order: 1
operations:
  - corporate-tax
  - corporate-tax-years
---

The corporate tax calculator (the `corporate-tax` tool and `/api/v1/corporate/tax`; no standalone page in the web app)
works out a year of federal and Ontario tax for one or more corporations: each one's active business income (negative
for a loss), investment income (from its T3 and T5 slips), dividends paid, and its last return as at the year end (GRIP
Schedule 53 line 590; the RDTOH from lines 530 and 545, with last year's eligible dividends and dividend refund, which
this year takes off them; the CDA, and in the advanced fields its parts from Schedule 89: the gains part, capital
dividends received, the life insurance part and the capital dividends paid, ITA s. 89(1) "capital dividend account";
those last two left empty are what the CDA leaves of the other parts, received above nil and paid below). Put associated
corporations in the same group to share the small business limit, and list dividends one pays another under "received",
with the payer's shares: its voting shares (*Voting shares*), those the one receiving them holds and those of the
persons it doesn't deal with at arm's length (*Not at arm's length voting shares*: those related to it, ITA s. 251(2),
and a personal trust it or one of them is a beneficiary of, s. 251(1)(b)), and the value of all its shares and of the
receiver's, at their fair market value with their votes (s. 186(4)(b)(ii)). Connected (it controls the payer with the
people it doesn't deal with at arm's length, over half the voting shares, s. 186(2), or holds more than
{source "ITA s. 186(4)(b)": 10%} of both the votes and the value, s. 186(4)), its Part IV tax is its share of the
payer's dividend refund, the part the payer's eligible RDTOH refunded going to its own eligible RDTOH (Schedule 3, note
5); otherwise the dividend is a portfolio dividend, taxed at {source "ITA s. 186(1)(a)": 38 1/3%}. The investment
income's eligible and non-eligible dividends are its T5 slips' (boxes 24 and 10), sent as one row of Schedule 3 from a
payer outside the request; a request gives each portfolio dividend its own row (`dividendsReceived`, no payer shares),
as Schedule 3 writes each row in dollars, and a plan year keeps each of its accounts' rows as the projection gave them.
A request may also carry T5 slips (`t5Slips`) with Canadian interest (box 13, summed with `investmentIncome.interest`
into Schedule 1 and Schedule 7 property income) and capital gains dividends (box 18, Schedule 6 line 875, ITA ss.
130.1(4)(b) and 131(1)(b)), which the projection fills from each account's T5 earnings. Enter a dividend from one of the
request's corporations as the payer designated it: where the payer elected its excessive eligible designation a separate
dividend (ITA s. 185.1(2)) or its capital dividends past its CDA a separate taxable dividend (s. 184(3)), the calculator
takes the receiver's portion of each separate dividend as not eligible (s. 185.1(2)(c), s. 184(3)(d)). A request may
give its capital dividends (`capitalDividends`) by the day each of the payer's dividends became payable (Schedule 89's
lines 100 and 120), adding up to its capital dividends: its part of each is its proportion of that day's separate
dividend; none given, it's taken to hold the same part of each. Likewise its eligible dividends (`eligibleDividends`) by
the day each was paid, against a payer's election made dividend by dividend (`excessiveDesignationClaims`: each eligible
dividend's day, its amount designated and the amount claimed on it, at most its share of the excess, s. 185.1(2)(a);
line 180 is their total). Each list is refused where it can't be: the claims' dividends past the eligible dividends
paid, a claim past its dividend, or a holder's part of a day's dividend past what the payer gives as paid that day. From
a payer outside the request, or one given with its own figures, enter it as received: those portions already among the
non-eligible. A payer in the request is given with its own figures (`payer`, API only) only with the last day of its
taxation year they are for (`payer.taxYearEnd`, Schedule 3 column D, line 220: a line for each of the payer's tax years
where its year end differs from the receiver's), and the row is then read as given, not from the payer's return. A
taxable dividend a trust received on the payer's shares, paid out to the corporation and designated to it on the trust's
return (ITA s. 104(19); its T3 slip's boxes 49 and 23), is the payer's dividend to the corporation, with the trust's id
(`designatedByTrustId`, API only): entered as the trust designated it, the payer's separate dividends already among what
the trust received, so no capital dividends (a capital dividend paid out through a trust is no dividend received) and
none by day. It's deducted (s. 112(1)) and bears Part IV tax as any other; the payer's shares are the trust's (the
payer's shareholdings name the trust as their holder), so it's connected where the trust's voting shares, with those of
the corporation and its other persons not at arm's length, are more than half (s. 186(2); the trust is among those
persons, s. 251(1)(b)), or where the corporation itself holds more than {source "ITA s. 186(4)(b)": 10%} of the votes
and value, its own shares (s. 186(4)(b)), taken on the day the trust paid it out. Where a dividend is received as part
of a series s. 55(2.1) describes, its safe income (`safeIncome`, API only: the income earned or realized after 1971 that
contributes to the gain on the share it's received on; from a payer of the request that gives its `openingSafeIncome`,
its account's part instead) has s. 55(2) apply: of the taxable dividend as received past it, what isn't its part of the
portion subject to Part IV tax not refunded in the series is a capital gain instead, and the Part IV on it refunded as a
consequence of a dividend paid as part of the series is given as `partIVRefundedInTheSeries` (API only; none, left out).
The day it was received (`receivedOn`, API only; left out, the year's end) is when that gain enters the capital dividend
account. It shows the tax by part (see [How a corporation is taxed](../planning/corporate-parts.md)), refunds, the
notional accounts with where each addition came from, next year's business limit (ground down by this year's taxable
capital over {ref tax/corporate/{year}/federal.json:businessLimitGrinds.taxableCapital.from as=dollars-million}, ITA s.
125(5.1)(a): *This year's taxable capital*, else last year's; one ticked *Associated last year* and alone this year has
this year's limit ground by it too, (ii)), the instalments (from last year's federal tax, Ontario tax and dividend
refund; each on the day it's due, ITA s. 157, and where that's a holiday the next day it may be paid on, Interpretation
Act s. 26; the balance-due day the same; both counted as the Act counts months, Interpretation Act s. 28, so a year
ending June 30 has its balance due August 30 or September 30 and its return due December 30, the day before the December
31 CRA's T4012 gives for a year ending on a month's last day), and the dividends that would recover the refundable tax
left. The year's own amounts: gifts to charities (deducted up to
{ref tax/corporate/{year}/federal.json:donations.netIncomeLimitShare as=percent} of net income, the rest carried forward
five taxation years), investment expenses (off the investment income), meals and entertainment paid to earn the business
or the investment income (only {ref tax/corporate/{year}/federal.json:mealsAndEntertainmentDeductibleShare as=percent}
deductible, ITA s. 67.1; the rest is added back on Schedule 1, line 121) and, under *life insurance proceeds*, each
policy's proceeds on a death with its adjusted cost basis immediately before (Schedule 89's Part 6): the year's proceeds
less the cost bases, nil at least, go to the CDA (s. 89(1) "capital dividend account" (d)); a row may give its policy's
own `id` (each once in the year), which a shares at death request's policy names. Under *salaries unpaid at the year
end*, each salary, wage or other remuneration the business income expensed and still owed at the year end, with the day
it's paid: one unpaid 180 days after the year end is added back on Schedule 1 (line 296) and deducted in the year it's
paid (ITA s. 78(4)): under *earlier years' salaries paid this year*, each with the year it was expensed in and the day
it's paid, one paid more than 180 days after that year's end is deducted (line 396); vacation pay and salary deferral
arrangements aren't among them. A corporation in an associated group whose other members aren't in the request is still
associated with them: give its share of the group's agreement and the others' together (Schedule 23 column 5), with
their adjusted aggregate investment income and taxable capital last year for the grinds; with its share left blank and
the others' given, it takes what theirs leaves (shared among the group's corporations in the request as below), and with
neither, its business limit is nil (ITA s. 125(2)). Not covered: the timing rules for the GRIP and the RDTOH. A capital
dividend is capital only up to the CDA just before it became payable (ITA s. 83(2)): under *the CDA by day*, each day's
capital gains (net), gifted securities gains (`CdaDay.giftedSecuritiesCapitalGains`), and capital dividends received and
paid (Schedule 89's Part 2B), so each dividend is tested on its own day, that day's other events and the policies paid
on it before its dividends; what the days leave of the year's gains and capital dividends is taken at the year end.
*Excess elected taxable*: what that day's capital dividends were past the account is a separate taxable dividend (s.
184(3)), with no Part III tax. A plan's year keeps the plan's days and policies. A corporation winding up pays its
shareholders; another corporation in the request that holds its shares receives those dividends only when they're
entered as received.

The result is the T2 by its schedules: Schedule 1 (net income for tax from the financial statements), lines 300 to 360,
Schedules 2, 4 and 7, the small business deduction (lines 400 to 428, with Schedule 23's columns for an associated
corporation), Schedule 33 and Part I. Under *This year: Schedule 1, claims and the business limit*: the business income
is as the financial statements have it, before the meals and gifts entered apart, with the *amortization* booked in it
(added back) and the *capital cost allowance* (taken off); the *provision for income taxes* only reconciles Schedule 1,
as do the statements' *gain or loss on disposal of assets*, left empty where they're the year's capital gains. A year
that *starts* after January 1 and is under 51 weeks has its business limit by its days (ITA s. 125(5)(b)). Where last
year ended in the same calendar year (the year starts after January 1 and the corporation isn't in its first), this is
its second taxation year ending in it: the opening then gives its taxation years that ended in the calendar year before
(`precedingCalendarYear`: from those years' returns, every year's adjusted aggregate investment income, Schedule 7 line
745, added, and the last one's taxable capital, Schedule 33 line 690, taxable income, line 360, and business limit, line
428), which the business limit's reductions read in place of last year's (ITA s. 125(5.1)); and a corporation associated
in both years with another gives what the first year's agreement allocated it (`firstYearBusinessLimit`, that year's
Schedule 23, column 6, before what that year assigned), this year's limit being the lesser of it and this year's
allocation, less what this year assigns (ITA s. 125(3.1), (5)(a)); what the first year assigned doesn't reach this year.
A year's start left empty, and last year's, are a full year back from its end, a month's last day staying its last: a
corporation whose years end on February 28 gives both where a February 29 falls in them (its year ending February 28,
2029 started February 29, 2028). Each *claim* left empty is chosen by the calculator: the most the year can use, taken
dividends first, then net capital losses, gifts and non-capital losses, each from what those before leave; the foreign
tax credit is claimed at the most its own year's tax, after the other deductions, covers and the rest of the foreign tax
deducted (s. 20(12)) where that lowers the tax, nothing without foreign income. An associated corporation's *share of
the group's business limit* is its Schedule 23 percentage (the others' their own, nil for all past
{source "ITA s. 125(3)(b)": 100%}), given on every member or none (a group where one member gives a percentage and
another leaves it out is refused); none given in the group, the calculator files the agreement that makes the group's
tax least before the lines' whole-dollar rounding (`LEAST_TAX`: each corporation first what covers its business income
on the larger of its federal limit after the grinds and the province's, then on the other; where it saves no more than
`LARGEST_INCOME_FIRST`'s, that one), or, with `policy.businessLimitAgreement` `LARGEST_INCOME_FIRST`, the one sharing
the limit after the grinds to the largest business income first; either as percentages to two decimals that never pass
{source "ITA s. 125(3)(b)": 100%}; where the group has corporations not in the request, the members share what the
others' given percentage leaves of it, and nil for all where that percentage is left out. Under *business limit assigned
to others*, a corporation assigns part of its business limit to a Canadian-controlled private corporation it pays for
services or property (T2 page 5, ITA s. 125(3.2)), one in the request or one not here (its taxation year's days given
then): what it paid it (line 500), the part for what that corporation provided it directly, the part of that it deducts
against its own income referred to in clause 125(1)(a)(i)(A) or (B), and the amount assigned (line 505), at most the
direct part less the part deducted, its year ending in the recipient's, the total within its own business limit (before
its days and its grinds, which then reduce what's left); in a group whose agreement the calculator chooses, it's given
at least the percentage its assignments need. Under *income from private corporations it serves*, a corporation gives
its business income from each such corporation (Schedule 7 line 610), which has the small business deduction only up to
what that corporation assigns it; one in the request gives what it assigns itself, one not here gives it on the row
(line 620), with the part provided directly, the part it deducts, and its year's last day. A corporation whose services
are provided by an *incorporated employee* (who would be an employee of those served but for it), with five full-time
employees or fewer and not paid by an associated corporation, carries on a personal services business (s. 125(7)): no
small business deduction or general rate reduction on that income,
{ref tax/corporate/{year}/federal.json:partI.personalServicesRate as=percent} more tax on it (s. 123.5), and the
expenses s. 18(1)(p) denies added back. *Last year's taxable income* is the last return's T2 line 360 (before losses
carried back to it): the small-CCPC test for quarterly instalments reads it (s. 157(1.2)(a), (1.3)), so it's needed
where instalments are due and paid quarterly or their frequency is left empty; none of the last return's figures given,
the year is the corporation's first and the test reads this year's alone. With last year's *business limit* (its own, T2
line 428) it decides whether the balance is due three months after the year end or two (s. 248(1) "balance-due day": for
a corporation associated this year, the totals of each member's own); the business limit empty, two. Tick *No tax year
ended last calendar year* for a corporation incorporated this year: in a group it adds nothing to those totals (s.
248(1) "balance-due day" (d)(i)(C)(II): their years that ended in the last calendar year), so the others' figures
decide; alone, it has no last year to be within its limit, so two months. Opened from a plan, its losses by year of
origin, the carry-back request, the balance sheet (Schedule 33) and the opening's, last year's, which stands in place of
its taxable capital, and the subsidiaries wound up into it last year (their taxable income and business limit, added to
its own for the balance-due day: s. 88(1)(e.9); one still among the corporations here, linked by its id with the day the
corporation first received an asset of it, counts nothing of its own for a year ended after that day in the others'
totals, (e.9)(iii), and reads its own without the addition; and the day their property was distributed with their
instalment bases, part of which joins this year's: Income Tax Regulations s. 5301(6)(c)), and those whose property is
distributed to it this year (each one's bases join its own for the instalments due after the day, s. 5301(6)(a), (7), so
the instalments are listed by day), are kept as the plan has them. A subsidiary's last taxable income (T2 line 360, the
opening's `taxableIncome`) is the one its balance-due day adds. For a subsidiary wound up into it, `windingUpCommenced`
is the day the winding-up commenced (empty: the day the property was distributed): the subsidiary's losses passed up are
the corporation's for its years commencing after that day (ITA s. 88(1.1), (1.2)). For a year commencing before it,
`lossesToPrecedingYear` elects them as the corporation's for its immediately preceding year instead (s. 88(1.1)(f),
(1.2)(d); given only where the winding-up commenced before the corporation's year; empty: the calculator elects). A
subsidiary wound up into it last year carries the same day on its opening's row (`windingUpCommenced`, before this year;
empty: the day its property was distributed, and neither given, none): a loss of the subsidiary's deemed the
corporation's for this year is carried back only to a preceding year that began after that day (s. 88(1.1)(c), (d): "not
deductible ... for any taxation year that commenced before the commencement of the winding-up").

Tick *Winds up at the end of the year* to see what a corporation's shareholders would get if it closed, before their own
tax. Enter its cash and other assets less what it owes (before this year's tax), its investments' value and cost base,
its shares' paid-up capital (Schedule 50 or the share register), and the tax paid by instalments. The investments are
sold, the gain taxed in the year (half to the CDA), and everything left after the year's tax is paid out: the paid-up
capital back tax-free, then the rest as a deemed dividend (s. 84(2)): as the calculator chooses them, capital up to the
CDA, eligible up to GRIP, the rest non-eligible, bringing back the RDTOH, which is paid out too. Dividends earlier in
the year count against the CDA and GRIP first. *Capital dividend elected* is the dividend the s. 83(2) election is made
on (T2054 line 100; a dividend of its own, so the election covers just it); empty: chosen by the calculator, up to the
CDA. Past the CDA the excess pays Part III tax (s. 184(2)). Its *share classes* (each class's shares issued, its paid-up
capital and, for a preferred class, what it's redeemable for, from the share register, and its *remaining property*,
whether its shares carry the right to receive what's left on dissolution, from its articles (its corporations statute:
one class at least has it; none chosen on any class: a sole class has it, else the classes without a redemption value, a
convention; a request where classes have shares issued and none has it is refused); the API's `windUp.shareClasses`;
*Shares issued* empty: those its holders hold, refused below them, and a class with none issued has no paid-up capital)
and its *corporate shareholders* (a row for each class a corporation holds: its shares, its cost base of them and the
dividends it received on them before; *Not at arm's length with*, the other holders' ids it doesn't deal with at arm's
length immediately before the winding-up (ITA s. 251(1)); *Not at arm's length with, at the distribution*, the ones it
doesn't deal with at arm's length when it receives the winding-up's dividends (s. 112(3.01)(a) reads them when each
dividend is received; empty: those immediately before, no change between them; the API's
`notAtArmsLengthPersonsAtTheDistribution`); *Owned since*, the latest day it acquired shares of the holding
(`ownedSince`; empty: not established, so every dividend on them counts), the rows with its *other shareholders*'
(holders outside the request, each a person, a trust or a corporation, and its shares of each class; the API's
`windUp.otherShareholders`); the API's `windUp.shareholders`) work out what each holder gets: each class with a
redemption value is paid it first, the rest goes to the issued shares of the classes with the right to the remaining
property alike, and each class's paid-up capital comes back from its part, the rest a dividend on its shares, each
holder's part by its shares of those issued (s. 84(2), class by class), what the other shareholders and the shares no
one here holds get no one's in the result (still in what's paid out); the result's *Wind-up by shareholder* gives each
holder's paid-up capital returned and dividends, and, from each holding's cost base and the dividends received on it
before (`adjustedCostBase`, `dividendsReceived`), its gain or loss on the shares, as for a subsidiary below (the
dividends excluded as s. 112(3.01) has them, next). Its parent under s. 88(1) is worked out from the shares: the
corporate shareholder owning at least {source "ITA s. 88(1)": 90%} of every class, every other share held by holders it
deals with at arm's length (one not listed is taken to); none without holdings entered. The result gives it (`parentId`,
each holder's `parent`); an other shareholder the shares would make the parent is refused (a parent outside the request
isn't covered). Wound up into its parent, it pays them out before the winding-up; or, `distributedOnWindingUp`, it
distributes all it has on the winding-up: no paid-up capital returned and no dividend (s. 88(1)(d.1)), the parent's gain
only past its cost base on the lesser of its shares' paid-up capital and all it has (s. 88(1)(b)), the others' gain or
loss on all they receive. A parent winding up with a subsidiary (the API's `windUp.subsidiaries`) given its cost base of
the shares has a capital gain on the paid-up capital its shares get back over that cost, or a loss below it less the
dividends received on them (ITA s. 112(3)); under s. 88(1) a gain only. Where the subsidiary here gives its share
classes, the parent is among its shareholders, its part what its shares of each class are paid (s. 84(2)); left out,
it's refused. Its holdings there, each class with its cost base and dividends, are then its shares: the cost base, the
dividends received and the holdings by when it acquired them are given there, not on the subsidiary's entry, and, paid
out, its payout share (its part is what its classes pay it). A subsidiary's *Owned since* is the latest day it acquired
the subsidiary's shares, as a holding's: the API's `holdings`, its shares by the day it last acquired them (`shares`,
`ownedSince`), each with the dividends received on them (`dividends`), s. 112(3.01)(b) read share by share and the
wind-up's dividends on them their part by shares; here one holding, its dividends the rows naming the subsidiary. The
dividends in its share bear Part IV tax as its share of the subsidiary's refund where it's connected with it (it
controls the subsidiary, or holds more than {source "ITA s. 186(4)(b)": 10%} of its votes and value: s. 186(2), (4); the
API's `shareholdings`, the subsidiary's classes and holders, which say which classes vote; not given, the shares its own
wind-up lists, each class voting and each share worth what the payout pays its class, where it lists the parent by
class, else one voting class of which it holds its payout share), else {source "ITA s. 186(1)(a)": 38⅓%} (s. 186(1)(a)).
Under s. 88(1) the subsidiary pays its paid-up capital back and its dividends before the winding-up, as above; or, its
own wind-up's `distributedOnWindingUp`, it sells its investments and distributes all it has on the winding-up: no
capital returned and no dividend (s. 88(1)(d.1)), its RDTOH and CDA the parent's (s. 87(2)(aa), (z.1)), so the parent
pays out what they bring. Not covered: another corporation of the request winding up with a subsidiary that distributes
on its winding-up (which is refused).

Shares of other corporations it holds that it distributes on its winding-up as they are, rather than selling them, are
rows under *shares it holds* (the API's `windUp.sharesDistributed`): the *Corporation* whose shares they are (one here
or outside the request), its *Shares*, their *Cost amount* (its adjusted cost base of them, ITA s. 248(1) "cost amount"
(b)) and their *Value* immediately before the winding-up. They're shared among its holders as its cash is, by the
classes' rights. Its parent's part passes at their cost amount, the parent's cost the same (s. 88(1)(a)(iii), (c));
every other part at their value (s. 69(5)), the gain on it taxed in the year; with no parent their value is among what
it pays out (s. 84(2)(a)). The value may be left empty only where the parent holds all its shares, which reads no value;
elsewhere it's refused. Where the parent last acquired control of the corporation whose shares they are, owned without
interruption since, *Value at control* and *Cost amount at control* are their figures then (the API's
`lastAcquiredControl`), and the parent's cost of its part is bumped by what it designates in its return (s. 88(1)(c),
(d)): *Bump designated*, at most the limits in (d)(ii) and (iii); empty: the calculator chooses (the request's policy).
No figures at control: no bump. The result's *Wind-up by shareholder* gives each holder's part and its cost
(`sharesReceived`).

Its interests in life insurance policies in force immediately before the winding-up are rows under *life insurance
policies* (the API's `windUp.lifeInsurancePolicies`): each one's *Cash surrender value* (what its surrender would pay,
without regard to policy loans, ITA s. 148(9)), its *Adjusted cost basis* (s. 148(9), from the insurer's statement) and,
where it differs from the cash surrender value, its *Value* (its fair market value; empty: the cash surrender value). A
policy paid out on a death before the winding-up isn't one of them: it's no longer in force, its proceeds are in the
wind-up's cash and its claim is the year's *life insurance* row (Schedule 89). Distributed to a parent that takes its
property under s. 88(1) (`propertyDistributed`), a policy passes at its value in what the corporation distributes, but
at its adjusted cost basis, its cost amount (s. 88(1)(a)(iii); s. 248(1) "cost amount" (f)), in the net cost amount that
limits the bump, with no income; the parent's cost is the basis, never bumped (it isn't capital property). Winding up
into its parent otherwise, paying out before or selling what it has on the winding-up, the corporation surrenders the
policy for its cash surrender value, whatever it's worth: the calculator's convention for those routes (the law would
let it pay the policy out in kind or sell it), so a policy worth more than its cash surrender value loses the difference
there; distributing in kind keeps it. Winding up to its holders, it distributes the policy to them at its value (s.
84(2)). Whichever corporation disposes of it has the excess of its cash surrender value over its basis as income from
property (s. 148(1)), a source of its own, so the investment income's expenses don't come off it (the API's
`investmentIncome.lifeInsurancePolicyIncome`, which a policy disposed of in another year can be given as). The value
can't be less than the cash surrender value: the policy can always be surrendered for that.

A loss on shares the corporation holds counts the dividends it received on them (ITA s. 112(3)), except those s.
112(3.01) leaves out: a dividend is left out when, on the day it was received, the corporation with the persons it
didn't deal with at arm's length owned {source "ITA s. 112(3.01)(a)": 5%} or less of the shares of each class of the
payer (a), and the winding-up is {source "ITA s. 112(3.01)(b)": 365 days} or more after the day it acquired the shares
(b, *Owned since*). Under *dividends on the wind-up shares*, each dividend it received on a holder's shares of a class
(the holder's id and the class's) or on a subsidiary's (the *Subsidiary*; the API's `dividends` of a holding or a
subsidiary): the day *Received*, on or after *Owned since* and not after the winding-up; the *Dividend*, a dividend
deductible under s. 112 or a capital dividend; the payer's issued voting shares and value that day, with the holder's
own and its not-at-arm's-length persons' (the dividends received's `payerShareholdings`, each class's fair market value
per share needed only where its value test decides, its share of the voting shares over that threshold without control,
s. 186(4)(b)); and *Not at arm's length with*, the ids it didn't deal with at arm's length that day. Empty payer shares:
not established, so the dividend counts. The dividends before it was owned are refused; the winding-up's own dividends
are read on the day of the winding-up from the persons at the distribution above.

A subsidiary that distributes all or substantially all of its property to the corporation on its winding-up under s.
88(1) is a row under *subsidiaries wound up into it*, whether it is another corporation here or outside the request (the
API's `subsidiaryDistributions`): its *Subsidiary* id and the day *Distributed on* (its instalment base joins the
corporation's from that day, Reg. 5301(6)). *Winding-up commenced* is the day the subsidiary's winding-up began, on or
before it; empty: the day it distributed. The losses the subsidiary passes on are the corporation's own for its years
beginning after that day (ITA s. 88(1.1), (1.2)). Where the winding-up began before the corporation's year, *Its losses
in the preceding year* says whether the corporation elects them deemed its own for its immediately preceding year
instead (s. 88(1.1)(f), (1.2)(d)); empty: it elects. For a subsidiary outside the request, tick *Outside the request*
and enter what its winding-up passes on from its last return (the API's `transferred`): its eligible and non-eligible
RDTOH less its dividend refund (T2 lines 525 and 540, s. 87(2)(aa)); its capital dividend account by its parts (Schedule
89 lines 084, 086, 088 and 094, s. 87(2)(z.1)); its GRIP at its last year end less the eligible dividends it paid past
it (Schedule 53 line 240, s. 89(6)); its taxable income (T2 line 360) and business limit (line 428) for its years ended
in the calendar year the corporation's year ends, which the corporation's small-business deduction takes into account
where it received an asset of the subsidiary on the winding-up (s. 88(1)(e.9)); and its instalment bases for the year of
the distribution, federal and provincial (with its province, T2 line 750, the corporation's when left out), first and
second, that the corporation adds to its own (Reg. 5301(6)). Its non-capital losses (Schedule 4 line 105, s. 88(1.1))
and net capital losses (line 205, s. 88(1.2)) are rows under *losses from subsidiaries outside the request*, each by the
end of the taxation year it arose in and the subsidiary's id. For a subsidiary paying out first rather than distributing
its property, only the capital dividend account and the losses are entered. For a corporation here none of these are
entered: the calculator works its return. On a *subsidiary* that winds up with the corporation, *Distributes its
property* is the distribution at cost amount of s. 88(1)(a); its investments' value and cost amount when the corporation
last acquired control of it, owned since, are what s. 88(1)(d) bumps the cost of them by, and *Bump designated* is the
part of that amount the corporation designates in its return (s. 88(1)(d)), at most the least of the limits in (d)(ii)
and (iii); empty: the calculator chooses.

Eligible dividends paid past the GRIP at the year end (an excessive designation) pay Part III.1 tax,
{ref tax/corporate/{year}/federal.json:partIII1TaxRate as=percent} of the excess (ITA s. 185.1(1); T2 line 710), with a
warning. The corporation can instead elect to treat the excess, or part of it, as a separate non-eligible dividend (s.
185.1(2)): *Excess elected non-eligible* (Schedule 55 line 180), no Part III.1 tax on it, and its refund the
non-eligible dividends'. A designation made to maintain or increase the GRIP artificially (s. 89(1) "excessive eligible
dividend designation" (c); the request's `artificialEligibleDesignation`) is the whole of the year's eligible dividends,
taxed at the {ref tax/corporate/{year}/federal.json:partIII1TaxRate as=percent} and a further
{ref tax/corporate/{year}/federal.json:partIII1ArtificialTaxRate as=percent} (s. 185.1(1)(b)), which no election takes:
Schedule 55 is written as with no designation past the GRIP and T2 line 710 adds that tax. Not covered: (c) is tested
dividend by dividend, and the request's flag is the year's, so a year where only some eligible dividends were designated
artificially can't be given. *Of them, designated past the GRIP* is last year's excessive designations (Schedule 53 line
310), which this year's GRIP doesn't take off. Losses carried back from the year to the three before take GRIP off this
year's, not theirs (s. 89(1) "general rate income pool", B): under *losses carried back*, each year before they reached
(Schedule 53's Part 2), its taxable income, small business income (the least of lines 400 to 428) and aggregate
investment income before the carry-back and after; the GRIP at the year end is less by the general rate factor times the
full rate taxable income they took. Losses a later year carried back to this one (the request's
`nonCapitalLossesCarriedBack` and `netCapitalLossesCarriedBack`) leave its GRIP as before them, worked with its claims
as they were then (`claimsBeforeFutureTaxConsequences`: Schedule 2 line 260 and Schedule 4 lines 130 and 225; left out,
the year's claims as given).

Capital dividends past the CDA immediately before each became payable pay Part III tax,
{ref tax/corporate/{year}/federal.json:partIIITaxRate as=percent} of the excess (ITA s. 184(2)), with a warning; it
isn't on the T2, so it's after the total tax, in the net tax. The corporation can instead elect to treat the excess as a
separate taxable dividend (s. 184(3)): to see that, enter the excess as non-eligible. A corporation winding up elects it
with *Excess elected a separate dividend*: its capital dividend is then the CDA's part, the excess a non-eligible
dividend refunded as the others are, and no Part III tax; left unticked, it doesn't elect. Not covered: a late eligible
designation (s. 89(14.1)).

Not covered: a corporation that isn't a Canadian-controlled private corporation, what the law asks of one that a
household's corporations never meet, and SR&ED investment tax credits. Quarterly instalments take the remittances and
returns of the last 12 months as made on time (ITA s. 157(1.2)(d)).

## Fields

- `CorporateTaxRequest.year`: The taxation year's tables the return is worked under; left out, the current year.
- `CorporateTaxRequest.precedingYears`: Up to three preceding taxation years, each as last assessed, so the calculator
  reassesses them for non-capital losses (against taxable income or Part IV tax, Schedule 4 lines 901 to 903 and 911 to
  913) and net capital losses carried back from this year (ITA s. 111(1)(a), (b), s. 186(1)(d), s. 152(6)(c)). Each
       entry is the calendar year its corporations' years end in: each corporation's three taxation years before this
       one, counted by its own years, so a corporation closing after its regular year end in this calendar year files
       the year that ended in it under this year's own entry, and two of its years ending in one calendar year (a short
       year) are two entries of that year, each its own year. Each corporation's years are given latest first.
- `CorporateTaxPolicy.carryBack`: How the year's own non-capital and net capital losses are carried back to
  `precedingYears` where `claims.carryBack`'s lines 901 to 903 or capital fields are left out
  (`MOST_TAX_A_DOLLAR_FIRST`).
- `CorporateTaxPolicy.businessLimitAgreement`: How an associated group's agreement on the business limit (T2 Schedule
  23, ITA s. 125(3)) is chosen where no member gives `businessLimitShare`: `LEAST_TAX` (left out), the percentages that
  make the group's tax least as the law works it before the lines' whole-dollar rounding, ties to
  `LARGEST_INCOME_FIRST`'s agreement, and filed only where the net tax as filed is less than with that one;
  `LARGEST_INCOME_FIRST`, the limit after the grinds to the largest business income first, each covering its own.
- `CorporateTaxYear.activeBusinessIncome`: The business's income as its financial statements have it (a loss negative),
  before the food, beverages, entertainment and gifts the request takes apart; Schedule 1 adds back and takes off what
  the Act doesn't allow or allows besides.
- `CorporateTaxYear.fromAssociatedCorporations`: Income from an associated corporation (such as inter-corporate loan
  interest, or in API requests rents/royalties) that the payer deducted from its non-PSB, non-SIB active business and
  ITA s. 129(6) deems active business income to the recipient (`deductiblePortion`, less any `expenses` incurred to earn
  it); tick `payerNotACcpcOrElected` for Schedule 7 line 540 (`s. 125(1)(a)(i)(C)`), which is excluded from both the
  federal small business deduction (`line 400` / `DD`) and provincial small business income, and taxed at the general
  corporate rate.
- `IncomeFromAssociatedCorporation.deductiblePortion`: Interest, rent or royalty income paid or payable by the
  associated corporation that was or may be deducted in computing its income from an active business carried on in
  Canada, deemed by ITA s. 129(6) to be income of the recipient from an active business carried on in Canada.
- `IncomeFromAssociatedCorporation.expenses`: The portion of `investmentIncome.expenses` made or incurred to gain or
  produce `deductiblePortion` (ITA s. 129(6)(a)(ii)); at most `deductiblePortion` and at most
  `investmentIncome.expenses`.
- `CorporateTaxYear.businessLimitAssignments`: What it assigns of its business limit to each Canadian-controlled private
  corporation it pays for services or property (T2 page 5, ITA s. 125(3.2)), by that corporation's id, in the request or
  not; line 515 is their total.
- `BusinessLimitAssignment.incomePaid`: What it paid that corporation that is that corporation's income referred to in
  clause 125(1)(a)(i)(B) (T2 line 500); for one in the request, its line 610 from this corporation.
- `BusinessLimitAssignment.incomeProvidedDirectly`: Of `incomePaid`, the part for services or property that corporation
  provided it directly (ITA s. 125(3.2)(a)'s income, the formula's A); nothing may be assigned without it.
- `BusinessLimitAssignment.deductibleAgainstSpecifiedIncome`: Of `incomeProvidedDirectly`, the part it deducts in
  computing its own income referred to in clause 125(1)(a)(i)(A) or (B) (ITA s. 125(3.2)(c)'s B); left out, none.
- `BusinessLimitAssignment.amount`: The business limit assigned (T2 line 505), at most `incomeProvidedDirectly` less
  `deductibleAgainstSpecifiedIncome` (ITA s. 125(3.2)(c)).
- `BusinessLimitAssignment.taxYearStart`: For a corporation outside the request, the first day of its taxation year the
  limit is assigned for, which this corporation's year must end in (ITA s. 125(3.2)(b)); one in the request gives its
  own, and it's left out.
- `BusinessLimitAssignment.taxYearEnd`: For a corporation outside the request, the last day of that taxation year.
- `CorporateTaxYear.incomeFromPrivateCorporations`: Its business income from each private corporation it or its
  shareholders hold an interest in (Schedule 7 Part 7), by that corporation's id, in the request or not; lines 615 and
  625 are their totals.
- `IncomeFromPrivateCorporation.income`: The part of its business income from services or property provided to that
  corporation, directly or indirectly (Schedule 7 line 610): out of the small business deduction but for the business
  limit that corporation assigns it.
- `IncomeFromPrivateCorporation.businessLimitAssigned`: What a corporation outside the request assigns it of its
  business limit (Schedule 7 line 620); one in the request gives it on its own return, and it's left out.
- `IncomeFromPrivateCorporation.incomeProvidedDirectly`: With `businessLimitAssigned`, the part of `income` for services
  or property provided directly to that corporation (ITA s. 125(3.2)(a)).
- `IncomeFromPrivateCorporation.deductibleAgainstSpecifiedIncome`: With `businessLimitAssigned`, the part of
  `incomeProvidedDirectly` that corporation deducts against its own income referred to in clause 125(1)(a)(i)(A) or (B)
  (ITA s. 125(3.2)(c)); left out, none.
- `IncomeFromPrivateCorporation.taxYearEnd`: With `businessLimitAssigned`, the last day of that corporation's taxation
  year it assigns for, which must be in this corporation's (ITA s. 125(3.2)(b)).
- `CorporateTaxYear.firstYearBusinessLimit`: The business limit its first taxation year ending in the calendar year was
  allocated (that year's T2 Schedule 23, column 6), for a later year ending in the same calendar year, associated in
  both with another corporation; left out, there is no such earlier year.
- `Opening.nonCapitalLossesByYear`: Of the non-capital losses carried forward, those whose year is known, each keyed by
  the last day of the taxation year it arose in (Schedule 4 Part 6, "Year of origin": `"2024-06-30"`); last year's by
  the day before this year starts, and none after it.
- `Opening.donations`: Gifts of earlier years not yet deducted (Schedule 2), each keyed by the last day of the taxation
  year it was made in (Part 6, "Year of origin"); none after the day before this year starts.
- `Opening.taxationYearEnds`: The last days of its taxation years (T2 line 061) from the earliest year of origin given
  to last year, the day before this year starts: given only where they aren't one in each calendar year (a short year
  beside another, or a calendar year a 53-week year skipped). Each ends at most 53 weeks (371 days) after the one before
  (ITA s. 249.1(1)(a)), and every key of the losses and gifts above is one of them. Left out: one in each calendar year.
- `Opening.netCapitalLosses`: Net capital losses of other years not yet applied (Schedule 4 Part 2), each keyed by the
  last day of the taxation year it was incurred in (Part 6, "Year of origin"): none after the day before this year
  starts, and none from 1988 to 2000.
- `Opening.taxOwing`: Last year's T2 balance still owing, its "Balance (amount A minus amount B)" (negative, a refund
  due): paid on last year's balance-due day.
- `Opening.partIIITaxOwing`: Last year's Part III tax (ITA s. 184(2), on capital dividends past the capital dividend
  account) not yet paid: on no line of the T2's balance, so given apart; paid with `taxOwing`.
- `Opening.earlierYearsAdjustedAggregateInvestmentIncome`: Schedule 7 line 745 of its taxation years before the last
  that ended in the same calendar year as the last, added; left out, the last was the only one to end in it.
- `Opening.precedingCalendarYear`: Its taxation years that ended in the calendar year before, given where last year
  ended in the same calendar year as this one (a second taxation year ending in it), and only then.
- `Opening.businessLimitShare`: Percentage of the associated group's business limit filed on Schedule 23 (column 5; ITA
  s. 125(3)) for the last taxation year when that year ended in the plan's start calendar year before the plan started;
  required when associated in that year, left out otherwise.
- `Opening.taxOwingDue`: Last year's balance-due day (ITA s. 248(1)), when last year's tax owing is due. Empty: worked
  out from `yearBeforeLast` or this year's conditions.
- `OutsideAssociates.businessLimitShare`: The percentage the group's T2 Schedule 23 for the calendar year assigns the
  corporations not in the request, together (column 5, ITA s. 125(3)). Left out: where the members give their own
  percentages, those are taken as the agreement's and the outside associates' counts as none in the total (ITA s.
  125(3)(a)); where the members' are left out too and the policy chooses them, the request doesn't know what the
  agreement assigns the others, which isn't the same as 0, and the members get none (ITA s. 125(2)). Given, the members
  share what it leaves of the limit.
- `UnpaidRemuneration.paymentDate`: The day it is paid; left out, not paid, or not by a day the request knows.
- `CorporateTaxYear.openingSafeIncome`: Its safe income on hand at the year's start (API only): the income earned or
  realized that contributes to the gain on its shares (ITA s. 55(2.1)(c)), last year's result's closing
  (`safeIncomeOnHand.closing`). Given, the calculator keeps the account: s. 55(2) applies to each taxable dividend it
  pays another corporation of the request (not on a winding-up), each holder's part of the opening given in the result
  (`safeIncomeByHolder`), so those rows leave their own `safeIncome` out. Left out, it keeps none.
- `CorporateTaxYear.gainOnDisposalOfAssets`: The gain on disposing of assets as the financial statements have it
  (Schedule 1 line 401), before what the Act does to a loss: a loss suspended (ITA s. 40(3.4)) or reduced by the
  dividends received on a share (s. 112(3)) is in the statements in full, and Schedule 6 takes it as the Act leaves it
  (`capitalGains`). It and `lossOnDisposalOfAssets` only reconcile Schedule 1: either given, the other is nil; neither,
  the statements' are taken to be `capitalGains` and `giftedSecuritiesCapitalGains`. T5 box 18's capital gains dividends
  are written with them.
- `CorporateTaxYear.lossOnDisposalOfAssets`: The loss on disposing of assets as the financial statements have it
  (Schedule 1 line 111), in full; see `gainOnDisposalOfAssets`.
- `CorporateInvestmentIncome.rentalIncome`: Rents less their expenses; negative is a loss from property.
- `CorporateInvestmentIncome.giftedSecuritiesCapitalGains`: Capital gains realized on the donation to a qualified donee
  of qualifying publicly traded securities, mutual fund shares or units, segregated fund interests, or prescribed debt
  obligations (ITA s. 38(a.1)), in addition to `capitalGains` and `schedule6`: taxable capital gain is
  {source "ITA s. 38(a.1)": 0%} (Schedule 6 line 895) with no Part I tax, aggregate investment income, or adjusted AII,
  while {source "ITA s. 89(1) \"capital dividend account\" (a)": 100%} of the gain enters the capital dividend account;
  enter the gift's fair market value in `donations` (s. 110.1(1)(a)), and any capital loss on gifted securities in
  `capitalGains` (s. 38(b)).
- `CdaDay.giftedSecuritiesCapitalGains`: Capital gains realized that day on qualifying gifts of securities (ITA s.
  38(a.1)), added to the CDA at {source "ITA s. 89(1) \"capital dividend account\" (a)": 100%} on that day before any
  capital dividends payable then.
- `CorporateInvestmentIncome.expenses`: The expenses to earn the investment income, deducted from it; more than it is a
  loss from property. Not from `lifeInsurancePolicyIncome`: a policy disposition gain is Subdivision d other income (ITA
  ss. 56(1)(j), 148(1)), and the investments' expenses aren't incurred to earn it.
- `CorporateT5Slip.payerId`: The id of the corporation, fund or institution that issued the slip.
- `EligibleDividendReceived.date`: The day the payer paid the dividend, as designated.
- `T2Schedule53PriorYear.yearsBefore`: How many years before the year this one is: 1 for the first previous taxation
  year, to 3.
- `WindUpYear.Holding.shares`: How many shares of the class the holder has; a holding of no shares isn't one, and a
  class's holdings, all its shares issued, divide its payout.
- `WindUpYear.Holding.shareClassId`: The share class of the corporation the holding is of.
- `WindUpYear.SharesOfAClass.shareClassId`: The share class of the corporation the shares are of.
- `WindUpYear.statedCapital`: The stated capital account of the corporation's shares where it gives no classes (its
  corporations statute keeps one for each class), from its balance sheet: what a purchase or redemption of its shares
  must leave its assets' realizable value at least (with its liabilities, under its corporations statute), read by the
  shares at death's redemption; above the paid-up capital after a grind of it (ITA s. 84.1(1)(a), 85(2.1)). Left out,
  `paidUpCapital`; left out with `shareClasses`, whose accounts are each class's.
- `WindUpYear.ClassOfShares.statedCapital`: The class's stated capital account, from the corporation's balance sheet, as
  `WindUpYear.statedCapital` for a corporation without classes. Left out, the class's `paidUpCapital`.
- `WindUpYear.OtherShareholder.holderId`: The person, trust or corporation outside the request holding shares; whether
  they deal at arm's length with the parent decides whether it is the parent (s. 88(1)).
- `DividendOnShares.date`: The day the dividend was received: on or after the holding's ownedSince, and not after the
  winding-up.
- `Subsidiary.shares`: The parent's shares of the subsidiary's payout, given with `issuedShares` in place of
  `payoutShare` so the ratio is exact in JSON (s. 84(2)).
- `Subsidiary.issuedShares`: All issued shares of the subsidiary's payout, given with `shares` in place of `payoutShare`
  (s. 84(2)).
- `Subsidiary.sharesPaidUpCapital`: The paid-up capital of its shares of the subsidiary, which the winding-up returns as
  far as its part goes, the rest a deemed dividend (s. 84(2)), and with the net cost amount what its shares are disposed
  of for when the subsidiary's property is distributed to it (s. 88(1)(b)). Refused where the subsidiary's wind-up lists
  the parent among its shareholders by class: its shares' part of each class's paid-up capital there is the figure (s.
  89(1)), and its part the subsidiary's own class-by-class split. Left out, the payout is taken as one class: the
  parent's dividend is its payout share of what's paid past the paid-up capital, its capital returned the rest of its
  part.
- `CorporateTaxYear.actualInstalments`: Actual instalment payments made on account of the year's tax (T2 line 840; ITA
  ss. 161(2), (2.2), 163.1). Left out: perfect on-time compliance is assumed with no instalment interest or penalties.
  Given (including `{}` with no payments, meaning none paid): payments sum to line 840 and `payments.charges` reports
  federal and provincial instalment interest and penalties.
- `ActualInstalments.payments`: The dated instalment payments made on account of the year's tax (empty for none paid).
- `InstalmentPayment.date`: The day the instalment payment was made (ITA s. 161(2)).
- `InstalmentPayment.amount`: The instalment amount paid on that day (T2 line 840).
