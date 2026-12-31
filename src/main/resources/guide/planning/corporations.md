---
title: "A corporation in the plan"
order: 14
---

Add each corporation on the **Businesses** page (under *Corporations & businesses*, alongside any sole proprietorships),
then choose it as the payer of the salaries and dividends it pays you. Select a corporation from the entity strip to
edit it across five tabs: *Business & operations*, *Accounts & debts*, *Shares & dividends*, *Opening & tax*, and
*Freeze & closing* (inter-corporate loans sit on the top-level *Inter-corporate loans* tab). Its year ends on its
`taxYearEnd`, December 31 where none is given.

### Business

Under *Business & operations*, enter its *Business income / yr* before the salaries the plan pays (from its financial
statements, or your accountant), along with optional *Starts* and *Ends* dates. *Running costs* (its own costs, such as
accounting, bank and investment-management fees) are listed in a searchable table: click a row to open its inspector
drawer and edit *Name*, *Category* (which decides how much it deducts, as for an expense it pays; see
[Expenses](../planning/corp-expenses.md)), *Amount* (annual accrued daily and booked at month end, or per payment when a
dated *Frequency* is chosen), *Starts*/*Ends* (or *Payment date* for a one-time cost), and *Deductible from* (*Auto* —
business income while the business runs, else investment income — *Business income*, or *Investment income*). *Advanced*
holds before-start business income and expenses and sales tax settings.

### Accounts

Under *Accounts & debts*, *Corporate accounts* lists chequing, savings, non-registered portfolio, shareholder loan (due
to shareholder), and due from shareholder (s. 15(2)) accounts; expand any row to edit its details. A corporate
*Non-registered portfolio* uses the same holdings editor as a household's (full parity; see
[Accounts](../planning/accounts.md)): choose *Distributions* (*Reinvest* / `REINVEST`, *To cash holding* / `TO_CASH` to
keep distributions inside the account's cash holding, or *Pay out to cash-flow account* / `PAY_OUT`), and switch between
*Summary* mode (*Cash balance (CAD)* and *Cash interest rate* defaulting to zero, *Invested market value*, *Adjusted
cost base*, *Annual return rate*, *Investment type*, and *Annual distribution yields*) and *Listed holdings* mode
(securities and `CASH` holdings whose interest rate defaults to zero, plus *Trading & rebalancing* rules). *Advanced*
holds scheduled gain realizations and T5/T3 slips before start. Foreign tax withheld is credited against its tax. Its
income and payments go through its cash-flow account, then its other cash in the order listed, then its investments
(drawing in-account cash first under summary cash or gain-ordered trading, then selling securities by the account's
trading rule, by value by default); a minimum balance is spent only when nothing else can pay. Spare cash stays in cash
unless a transfer invests it. A shareholder loan account (due to shareholder) is one of its accounts: see
[Expenses and shareholder loans](../planning/corp-expenses.md).

### Shares and declared dividends

Under *Shares & dividends*, configure *Share classes* (common, discretionary, or preferred, with paid-up capital, stated
capital, and expandable class options), *Shareholders* (expanding a row to edit shareholdings per class), and *Declared
dividends*. Clicking a row in the searchable *Declared dividends* table opens its inspector drawer to edit *Name*,
*Share class*, *Dividend type* (*Non-eligible*, *Eligible*, or *Capital (CDA)*), *Amount rule* (*Fixed*, *CDA balance*,
*GRIP balance*, *ERDTOH*, or *NERDTOH*), *Frequency*, and *Starts*/*Ends* (or *Payment date* for a single dividend).
*Advanced* holds excluded-shares TOSI facts and s. 74.4 property transfers.

### Last return

Under *Opening & tax*, enter carry-forwards and balances from the last T2: GRIP (Schedule 53 line 590), RDTOH (lines 530
and 545, with last year's eligible dividends and dividend refunds, which come off them this year), CDA (Schedule 89,
with its gains part: the untaxed part of its gains less the unallowed part of its losses; empty, the whole CDA; and its
life insurance part: every policy's proceeds less its cost basis since it began; empty, nil), last year's adjusted
aggregate investment income (Schedule 7), net capital and non-capital losses (Schedule 4), last year's taxable income
(T2 line 360: the small-CCPC test for quarterly instalments reads it, ITA s. 157(1.2)(a), so it's needed where
instalments are due and paid quarterly or their frequency is left empty; none of these given, the plan's first year is
the corporation's first, with no year before it to test), and last year's federal tax, Ontario tax and dividend refund
for this year's instalments. *Associated last year*: it was associated with another corporation last year; alone this
year, its limit is then ground by its own taxable capital at this year's end rather than last year's (ITA s.
125(5.1)(a)(ii)). *No tax year ended last calendar year*: it was incorporated in the plan's first year; in an associated
group it adds nothing to last year's taxable incomes and business limits its balance-due day tests (ITA s. 248(1)
"balance-due day" (d)(i)(C)(II)). A subsidiary wound up into it the year before the plan (ITA s. 88(1)) goes in the plan
file, in its `opening` as `woundUpSubsidiaries`, each with the subsidiary's last taxable income and business limit: its
first balance-due day reads them with its own (s. 88(1)(e.9)); with `distributionDate` (the day its property came to the
corporation) and the subsidiary's `firstInstalmentBase` and `provincialFirstInstalmentBase` (under its own province's
Act, the province as `province`, the corporation's when left out), part of them joins the first year's instalment bases
(Income Tax Regulations s. 5301(6)(c)); with `gripAddition` (the subsidiary's GRIP passed to it, added at the first
year's end, Schedule 53 line 240, ITA s. 89(6)), `nonCapitalLosses` (its non-capital losses passed to it, Schedule 4
line 105, by the corporation's year in which each of the subsidiary's loss years ended, ITA s. 88(1.1)) and
`netCapitalLosses` (its net capital losses passed to it, each at its loss year's inclusion rate, by the corporation's
year in which the loss year ended; in full, Schedule 4 line 205, ITA s. 88(1.2)), the losses deductible from the first
year; the plan's own closings into a parent fill it. Last year's tax counts towards the instalments prorated to 365 days
by last year's days (Income Tax Regulations s. 5301(1)): a last year that wasn't the calendar year goes in the plan
file, in its `opening` as `taxYearStart` (the last T2's line 060; it ends the day before its taxation year that includes
the start); one of fewer than 183 days adds `lastYearOfMoreThan182Days`, the last year before it of more than 182 days
(its `taxYearStart` and `taxYearEnd`, lines 060 and 061, and its `federalTax` and `provincialTax`, lines 700 and 760),
whose tax the instalments count where it's more (s. 5301(3)). Gifts not yet deducted (Schedule 2) go in the plan file,
in its `opening` as `donations`. Its taxable capital (ITA s. 181.2), which grinds the small business limit from
{ref tax/corporate/{year}/federal.json:businessLimitGrinds.taxableCapital.from as=dollars-million}: last year's Schedule
33 line 690 (`taxableCapital`), or in the plan file the balance sheet it was worked out from, in its `opening` as
`balanceSheet`, one field per Schedule 33 line (`capitalStock` 103, `retainedEarnings` 104, `loansAndAdvances` 108,
`deficit` 122, `sharesOfOtherCorporations` 401, ...: lines 101 to 124 and 401 to 405, each named as the form names it),
not both; its loans and advances include your shareholder loans to it. Each year end moves its retained earnings by its
income after tax less its dividends (the change in its net assets, its investments at their value), its loans and
advances by what you lent it or it repaid, and its investment allowance (lines 401, 403 and 404, ITA s. 181.2(4)) by
what its investment accounts hold of shares of corporations, their bonds and notes and banks' long-term debt: in the
plan file, each investment's `type` (`SHARE_OF_A_CORPORATION`, `DEBT_OF_A_CORPORATION`,
`LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION`), or a summary's `investmentType`; any other type
(`UNIT_OF_A_MUTUAL_FUND_TRUST`, `DEBT_OF_A_GOVERNMENT`, `CASH`) or none is not in the allowance, nor is a deposit. The
rest stays as entered. Given only line 690, it's read as the total: your loans to it, what it holds of the allowance's
assets, and the rest retained earnings.

### Associated group

Associated corporations share the {ref tax/corporate/{year}/federal.json:businessLimit as=dollars} small business limit,
such as an OpCo and the HoldCo that owns it. Association is worked out each year from the shareholders as entered (ITA
s. 256: control by votes or by value, related controllers with a quarter of a class, through a third corporation; see
the [association calculator](../corporate/association.md)), the shares valued from the corporation's opening assets;
corporations in the same group here are associated as well, for what the plan can't show (control in fact, shareholders
outside the plan). A child under 18's shares count as a parent's (ITA s. 256(1.3)), but not those of a corporation the
child manages without a significant degree of the parent's influence: give those under the child's *Manages
independently* (a person's or a dependant's). Once the others in its group have closed, a corporation's limit is ground
by its own taxable capital for the year after (ITA s. 125(5.1)(a)(ii)).

### Closes

A date or an event (the day before your retirement, a death; not another corporation's closing), for a corporation held
by another. Its business stops that day; at that year end it sells its investments, settles its tax and pays everything
left up to its holders class by class (a class with a redemption value that value first, the rest by shares alike), each
holder by its shares of the class: each class's paid-up capital back first (not a dividend, ITA s. 84(2)), the rest a
dividend on it, capital dividends first, then taxable dividends that bring back its refundable tax. One holding shares
of another of the plan's corporations still open after it closes needs one corporation holding all its shares (ITA s.
88(1)); with other holders the plan is refused. Optimize can search when.

### HST method

With the quick method and its yearly sales, the HST it keeps is added to its business income each year, while last
year's revenue with HST was up to {ref tax/hst/on.json:quickMethod.maximumAnnualSupplies as=dollars}, less the HST on
its taxable running costs (rent, supplies, software), which the quick method can't claim back. After a year over it, an
annual filer's method ends with that year and another's after the next year's first quarter; it keeps nothing after
while last year's revenue is over the limit. *Other HST method from* switches method from that year on. See
[HST](../hst/hst.md).

### HST returns

How often it files its HST returns: an election, or last year's period, kept while its sales allow it; by its sales,
quarterly. It decides when an over-the-limit year ends the quick method.

### Instalments

The schedule CRA's rules give (see [When tax is paid](../planning/payments.md)), or monthly, quarterly or none.

### Business income before the start; Expenses before the start

For a plan starting after the first day of the corporation's taxation year that includes the start (January 1 for a
December 31 year end, or the day after its prior `taxYearEnd`): what its business earned and spent from that day to the
plan's start, from its books. Its first T2 is that whole taxation year's (ITA s. 249(1)), so it takes these with what
the plan earns from the start, and the salaries it paid you before the start (as its wages, with its employer CPP and
EI); no money moves, its opening cash being after them. Left blank, its T2 takes the plan's own business income and
running costs for those days (a running cost with no start runs from its taxation year's first day, as an undated
business income does), and the HST the quick method kept on its sales in them, as it takes the salaries the plan's pay
schedule gives before the start; given, the business income includes what it kept. Leave out of both figures the
interest on a loan to or from another of the plan's corporations (Inter-corporate loans): the plan works out what
accrued on it before the start from the loan itself, for the borrower's deduction and the lender's income, so interest
entered here as well would be counted twice. Its accounts' income before the start is each account's own. Ignored for a
plan starting on that taxation year's first day.

### Last year's instalments owing at start

An instalment of last year's tax still to pay when the plan starts, as the corporation's statement of account shows it:
its due date and amount (one due December 31, a Sunday, is payable on January 2, past New Year's Day: Interpretation Act
s. 26). Each is paid on its day from the corporation's cash, and comes off its net assets until then; Tax owing at start
is last year's balance after all of them.

### Remits payroll quarterly

Payroll deductions are remitted quarterly, on the 15th of the month after each quarter, in the years its average monthly
withholding in either of the two calendar years before is under
{ref payroll/remittances.json:remitterTypes[0].averageMonthlyWithholdingBelow as=dollars}; ticking it says it has
remitted and filed everything on time over the last 12 months, which CRA also asks (Income Tax Regulations s.
108(1.12)). One the second year before makes an accelerated remitter stays one unless it also elects the year before's
average. Otherwise, as CRA requires.

### Elects the year before's average

The corporation has elected, and told CRA, to remit by the calendar year before's average monthly withholding where the
second year before's would make it an accelerated remitter and the year before's is lower (Income Tax Regulations s.
108(1.11)): under {ref payroll/remittances.json:remitterTypes[1].averageMonthlyWithholdingBelow as=dollars} it remits
monthly, and quarterly where that year is under
{ref payroll/remittances.json:remitterTypes[0].averageMonthlyWithholdingBelow as=dollars} and it remits payroll
quarterly; under {ref payroll/remittances.json:remitterTypes[2].averageMonthlyWithholdingBelow as=dollars}, twice a
month.

### Payroll remitted, second year before; the year before

For each of the two calendar years before the plan's first, what the corporation and each corporation associated with it
were required to remit for payroll (the employees' income tax, CPP and EI withheld and the employer's CPP and EI), and
the months it was for (empty: 12), as CRA's statements of account (PD7A) give them. Their quotient is the year's average
monthly withholding (Income Tax Regulations s. 108(1.2)). The second year before's sets its remitter type in the plan's
first year (s. 108(1.1)): twice a month from
{ref payroll/remittances.json:remitterTypes[1].averageMonthlyWithholdingBelow as=dollars}, four times a month from
{ref payroll/remittances.json:remitterTypes[2].averageMonthlyWithholdingBelow as=dollars}; either year under
{ref payroll/remittances.json:remitterTypes[0].averageMonthlyWithholdingBelow as=dollars} lets it remit quarterly where
it opts in (s. 108(1.12)); the year before is the second year before of the plan's second year. A year left empty, or
with nothing remitted, has no average: the corporation remits monthly, by the 15th of the next month (s. 108(1)). The
plan works out its own years after.

### Top up its cash-flow account

When its other accounts cover what its cash-flow account can't pay, as the household's
[Top up the cash-flow account](../planning/strategy.md#top-up): each day for that day's payments, or once a month, on
the month's first payment day, for what leaves it that month less what reaches it and what it holds. Money drawn ahead
from investments is sold then, and waits in cash.

### Inter-corporate loans

A loan entered on the *Inter-corporate loans* tab of **Businesses** (`interCorporateLoans` in the plan file) between two
corporations in the plan (`lenderId` and `borrowerId`), such as a HoldCo loan to an operating subsidiary or a
zero-interest upstream loan to a parent. Advances with no date and `interestOwingAtStart` set opening balances already
on their balance sheets at the start of the plan; dated advances and repayments move cash between their cash-flow
accounts on those days, with scheduled repayments paying unpaid prior interest oldest first before principal. Simple
daily interest accrues at `interestRate` and settles each December 31 (or when either corporation closes or winds up):
the lender includes the year's accrued interest (ITA s. 12(3)), and when `interestDeductible` is true (s. 20(1)(c)(i)),
the borrower deducts it from `deductibleFrom` (empty: business income while the business runs, else investment income).
Where an associated active borrower deducts it from business income, ITA s. 129(6) deems the lender's interest active
business income for Schedule 7. Each takes the interest by its own taxation year's days; the year that includes the
start takes its days before the start too, at `interestRate` on the principal owed at the start, as paid before the
start unless `interestOwingAtStart` has it (no money moves); so the borrower's expenses before the start and the
lender's business income before the start are entered without it. Principal enters Schedule 33 lines 402 and 108, and
interest still unpaid after 365 days enters line 111.

### Results

Each year the plan works out its tax, sells investments when it's short of cash, and reports its balances and notional
accounts on the **Businesses** tab of **Results**, with its net assets (what's still owed, its tax and unpaid salaries,
comes off them) and when it has closed. Its net assets count in the total net worth beside the household's.

### Why the portfolio's yields matter

Inside a corporation, interest, foreign income and dividends are taxed every year (at about
{source "Part I on investment income: 38% less the 10% abatement, plus 10⅔% and Ontario 11.5%": 50%}, partly refunded
when it pays dividends), while unrealized growth isn't taxed until sold. A portfolio entered with no yields grows
untaxed and makes leaving money in the corporation look better than it is, so enter realistic yields. Passive income
over {ref tax/corporate/{year}/federal.json:businessLimitGrinds.passiveIncome.threshold as=dollars} a year also shrinks
the group's small business limit (see [Passive income](../corporate/passive.md)).

## Fields

- `Corporation.province`: the province it is established in, and incorporated under; empty, where most of its votes'
  holders live at the start.
- `Corporation.taxYearEnd`: the month and day each of its taxation years ends (`--MM-dd`), the "Tax year-end" of its T2
  (line 061), or for a new corporation the year end its articles or first return set; empty, December 31. A February 29
  end is February's last day every year.
- `Corporation.distributedOnWindingUp`: when true on a closing subsidiary wholly owned by a parent corporation in the
  plan, distributes its remaining cash in kind under ITA s. 88(1) instead of paying paid-up capital and wind-up
  dividends, transferring its ERDTOH, NERDTOH, CDA, GRIP and losses to the parent.
- `Corporation.associatedGroup`: a label for corporations associated besides what their shareholdings make them (control
  in fact, shareholders outside the plan): the same value is the same group; empty, as the shareholdings say.
- `Corporation.openingSafeIncome`: safe income on hand (ITA s. 55(2.1)(c)) at the plan's start, from the year before;
  when set, the corporate tax calculator keeps the account each year (its income after tax less its taxable dividends
  paid) and recharacterizes the part of an intercorporate taxable dividend past the holder's part of it as a capital
  gain under s. 55(2). Empty: not enforced.
- `Corporation.smallBusinessCorporation`: exempts transfers to it from the corporate attribution rule.
- `Corporation.specifiedInvestmentBusiness`: its investing is itself a business, a question of fact: for TOSI it carries
  on a business every year until it closes, its income staying investment income; false, without business income it only
  invests.
- `Corporation.quarterlyRemitter`: it remits payroll deductions quarterly in the years it may (average monthly
  withholding under the threshold in either of the two years before); left out, it doesn't.
- `Corporation.instalments`: how its tax instalments are paid; empty, as the corporate tax calculator chooses, quarterly
  where it qualifies as a small CCPC, else monthly.
- `Corporation.topUp`: when its funding sources top its cash-flow account up for what it can't pay: on each payment's
  day (DAILY), or on a month's first payment day for the month's (MONTHLY).
- `Corporation.UnpaidRemittance.dueDate`: the day it is due, then paid from the corporation's cash.
- `Corporation.UnpaidInstalment.dueDate`: the day the last year's instalment still to pay is due, then paid from its
  cash.
- `Corporation.PayrollTaxOwing.dueDate`: the day the payroll tax owing at the start is due, then paid from its cash.
- `Corporation.PayrollTaxBefore.yearsSubjectToTax`: the calendar years before the plan's first it was subject to payroll
  tax (those it paid remuneration in the province in, owing tax or not); none given, the plan's convention; an empty
  list, no years before.
- `Hst.method`: REGULAR, where what it collects less input tax credits goes to CRA, or QUICK, where it keeps part
  (income).
- `Hst.MethodChange.method`: the method it uses from that year on.
- `Hst.MethodChange.fromYear`: the calendar year the first fiscal year using the method ends in; the method applies from
  that fiscal year's first day (the corporation's taxation year; a person's business's, the calendar year).
- `Hst.revenue`: its yearly sales before HST, in start-date dollars (indexed like the business income).
- `Hst.taxableExpenses`: its yearly running costs HST is charged on, before HST, in start-date dollars: rent, supplies,
  software, not salaries, insurance or interest.
- `Hst.businessType`: the kind of business, which sets the quick method's remittance rate.
- `Hst.reportingPeriod`: empty, the one its threshold amount sets.
- `RunningCost.frequency`: any dated payment frequency (`SINGLE`, `WEEKLY`, `BIWEEKLY`, `QUADRI_WEEKLY`, `SEMI_MONTHLY`,
  `MONTHLY`, `QUARTERLY`, `SEMI_ANNUALLY`, `YEARLY`), each payment `amount` on its scheduled dates; empty: a yearly
  amount accrued by days and paid at month end. Required for `CONVENTION`.
- `RunningCost.category`: what the cost is for tax (general, or a category the law limits — including `CONVENTION`,
  deductible from business income for up to two conventions per taxation year under ITA s. 20(10); meal portions under
  s. 67.1(3) are entered separately as `MEALS_AND_ENTERTAINMENT`).
- `RunningCost.deductibleFrom`: the income it is deducted from; empty, its business income while its business runs, else
  its investment income.
- `InterCorporateLoan.interestRate`: the simple annual interest rate accrued daily on outstanding principal (`0`
  allowed).
- `InterCorporateLoan.interestDeductible`: whether the borrower uses the borrowed money to earn income from a business
  or property (ITA s. 20(1)(c)(i)), allowing the year's accrued interest to be deducted.
- `InterCorporateLoan.deductibleFrom`: the income source (`BUSINESS_INCOME` or `INVESTMENT_INCOME`) the deductible
  interest comes off; empty, business income while the borrower's business runs, else investment income.
- `InterCorporateLoan.interestOwingAtStart`: interest owed for years before the plan's start that is unpaid on the start
  date (ITA s. 12(3): already the lender's income).
- `InterCorporateLoan.Advance.date`: the day a scheduled advance moves from the lender's cash into the borrower's; empty
  where that principal is already owed on the start date.
- `InterCorporateLoan.Advance.amount`: the principal amount lent on that date (or owed at the start when `date` is
  empty).
- `InterCorporateLoan.Repayment.date`: the day a scheduled repayment moves from the borrower's cash into the lender's.
- `InterCorporateLoan.Repayment.amount`: the scheduled payment on that day, allocated FIFO to prior unpaid interest
  first and then to principal, capped at what is owed.
