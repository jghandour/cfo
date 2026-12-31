package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableList;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.*;
import com.jagsits.financial.corporate.tax.CorporateT5Slip;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.planning.account.AccountGrowth;
import com.jagsits.financial.planning.account.AccountLedger;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.GainSource;
import com.jagsits.financial.planning.flow.MoneyFlow;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.funding.*;
import com.jagsits.financial.planning.investment.*;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Funding goes through the shared chain ({@link FundingChain}): the cash-flow account, then its other cash accounts in
 * the order listed (each draw a transfer into the cash-flow account), then its investments shared by value (each draw a
 * sale and the gain it realizes), minimum balances last; what nothing funds is a shortfall. A transfer between two of
 * its accounts moves what its source can fund. No balance goes negative.
 */
final class CorporateYearRun implements FundingChain.Sources, CorporateFlow.Application {

    private final CorporationId id;
    private final TaxYear taxYear;
    /**
     * The calendar year its taxation year ends in (s. 249(1.1)): the key of its year's trades among every owner's
     * ({@link TradeRecord}, which works the days from the year end) and the year a plan's span to realize gains in
     * covers, never its days.
     */
    private final Year year;

    private final List<CashSource> cash = new ArrayList<>();
    private final CashSource cashFlowAccount;
    private final List<InvestmentSource> investments = new ArrayList<>();
    private final List<AccountLedger> loans = new ArrayList<>();
    private final Map<AccountId, AccountLedger> loansById = new LinkedHashMap<>();
    private final List<Source> accounts = new ArrayList<>();
    private final List<AccountLedger> ledgers;

    private final Map<FundingSourceId, Source> byId = new HashMap<>();
    private final Map<FundingSourceId, FundingSource> allSources = new HashMap<>();
    private final CorporateDebtBook debtBook;
    private final List<FundingSource> debtSources = new ArrayList<>();
    private Map<DebtId, DebtYear> closedDebts = Map.of();
    private final LocalDate opened;
    private final CorporateBookedFlows booked;
    private final FundingChain chain;
    private final FundingPolicy funding;
    /**
     * Dividends declared to plan corporations and trusts it couldn't pay: not paid (its corporations statute's
     * solvency test), so not received either.
     */
    private Money unpaidDividends = Money.ZERO;

    private Money partIIIPaid = Money.ZERO;
    private Money partIIIShortfall = Money.ZERO;

    private final SortedMap<LocalDate, Money> gainsBeforeStart = new TreeMap<>();
    /** What its declared dividends may still pay this year ({@link Holds#declared}); none: no limit. */
    private @Nullable Money declaredLeft;

    private Money declaredPaid = Money.ZERO;
    private final List<CorporateYear.PaymentRoom> paymentRooms = new ArrayList<>();
    /** The year's redemptions of earlier estates' shares, each with its payment (estateRedemptionsShort). */
    private final Map<CorporateFlow.EstateRedemption, Paid> estateRedemptions = new LinkedHashMap<>();
    /** Held in trust (ITA s. 227(4)), not its to pay with. */
    private Money inTrust;
    /** {@link Holds#forTheCrown}. */
    private final Money heldForTheCrown;
    /** {@link Holds#crownShare}. */
    private final Rate crownShare;
    /** {@link Holds#statute}. */
    private final @Nullable CorporationsStatute statute;
    /** {@link Holds#closingDay}. */
    private final @Nullable LocalDate closingDay;
    /** {@link Holds#interCorporateClosingOwed}. */
    private final Money interCorporateClosingOwed;

    /** s. 54. */
    private final PropertyTrades properties;

    /** Read-only view of the shared trade record; mutations go through {@link #publisher}. */
    private final TradeQueries trades;

    /** Shared trade record for publishing and filing; {@code null} on copied/quoting runs. */
    private final @Nullable TradeRecord publisher;
    /** Draws from the others pass through it. */
    private CashSource payer;

    private LocalDate cursor;
    /** The year's flows by day, as {@link #start} took them; none before. */
    private sealed interface Lifecycle permits NotStarted, Running, Finished {}

    private enum NotStarted implements Lifecycle {
        INSTANCE
    }

    private static final class Running implements Lifecycle {
        List<List<CorporateFlow>> days;
        List<LocalDate> dates;
        int next;

        Running(List<List<CorporateFlow>> days, List<LocalDate> dates, int next) {
            this.days = days;
            this.dates = dates;
            this.next = next;
        }

        Running copy() {
            return new Running(days, dates, next);
        }
    }

    private enum Finished implements Lifecycle {
        INSTANCE
    }

    private Lifecycle lifecycle = NotStarted.INSTANCE;
    private final TopUp topUp;
    private boolean drawingAhead;

    private final AccountGrowth<CorporateFlow> growth;
    private final boolean anyRocSecurity;
    private final List<Portfolio> investmentPortfolios;

    private final Market market;
    /** The day after its run's last: the day after its taxation year's last, or a wind-up's day. */
    private final LocalDate ends;
    /**
     * Its closing day, closing this year before its run's last: the last of the corporation, so it sells what it holds
     * then and trades nothing after (its winding-up begins; s. 40(3.4)(b)(v)(B), s. 88(1)); none, otherwise.
     */
    private final @Nullable LocalDate closes;
    /**
     * Closing at its run's end, its year as it stood before the closing sold what it held, but for what the sale gained
     * and what it paid up (beforeClosing); none till then.
     */
    private CorporationsYear.BeforeClosing.@Nullable BeforeClosingBuilder standing;
    /** Closing at its run's end, its gains realized before the closing's sale. */
    private Money realizedBeforeClosing = Money.ZERO;

    /**
     * What other owners' superficial losses add to the cost base of what it bought (s. 53(1)(f)), by the day, not yet
     * added: each at the end of its day.
     */
    private final TreeMap<LocalDate, Map<PropertyTrades.Held, Money>> costPending = new TreeMap<>();

    /** What other owners' superficial losses add to the cost base of what it bought this year, by the day, every one. */
    private final SortedMap<LocalDate, Map<PropertyTrades.Held, Money>> costAdded;

    /**
     * What such additions of earlier years left in the cost base of what it held as the year opened, by holding: in its
     * cost base already, not in its books.
     */
    private final Map<PropertyTrades.Held, Money> costHeld;

    /** The day before it opened: every sale of the year is after it. */
    private final LocalDate beforeOpening;

    /**
     * When valued while open (December 31 inside a non-December taxation year): the day it is valued on, so trade
     * queries evaluate through that day without publishing or mutating {@link #trades}. None for normal runs.
     */
    private @Nullable LocalDate valuedOn;

    private TradeRecord.@Nullable Valued valuedTrades;

    /** Marks this run as a read-only valuation on {@code day} (never published to {@link #trades}). */
    void valueOn(LocalDate day) {
        this.valuedOn = requireNonNull(day);
        this.valuedTrades = null;
    }

    private TradeRecord.Valued valuedTrades() {
        var day = requireNonNull(valuedOn);
        if (valuedTrades == null) {
            valuedTrades =
                    trades.corporationValued(id, taxYear.toBuilder().end(day).build(), properties);
        }
        return valuedTrades;
    }

    /**
     * @param cash its cash ledgers at the year's opening, each with its minimum balance this year
     * @param costAdded what other owners' superficial losses add to the cost base of what it bought this year, by the
     *     day: the 30-day period's end (s. 53(1)(f), s. 54 "superficial loss" (b))
     * @param costHeld what such additions of earlier years left in the cost base of what it held as the year opened
     *     ({@link #costAddedLeft}), by holding
     * @param holds what it holds back from what it pays, as its round's key has it
     */
    CorporateYearRun(
            CorporationId id,
            TaxYear taxYear,
            LocalDate opened,
            Map<AccountLedger, Money> cash,
            AccountId cashFlowAccountId,
            List<AccountLedger> investments,
            List<AccountLedger> loanLedgers,
            FundingPolicy funding,
            TopUp topUp,
            Market market,
            TradeRecord trades,
            LocalDate ends,
            @Nullable LocalDate closes,
            SortedMap<LocalDate, Map<PropertyTrades.Held, Money>> costAdded,
            Map<PropertyTrades.Held, Money> costHeld,
            Holds holds,
            CorporateDebtBook debtBook) {
        this.id = id;
        this.taxYear = requireNonNull(taxYear);
        this.opened = opened;
        this.debtBook = requireNonNull(debtBook);
        declaredLeft = holds.declared();
        inTrust = holds.inTrust();
        heldForTheCrown = holds.forTheCrown().atLeastZero();
        crownShare = holds.crownShare();
        statute = holds.statute();
        closingDay = holds.closingDay();
        interCorporateClosingOwed = holds.interCorporateClosingOwed();
        this.costHeld = Map.copyOf(costHeld);
        beforeOpening = opened.minusDays(1);
        costAdded.forEach(
                (day, added) -> costPending.put(day, Collections.unmodifiableMap(new LinkedHashMap<>(added))));
        this.costAdded = Collections.unmodifiableSortedMap(new TreeMap<>(costPending));
        this.year = Year.from(taxYear.end());
        this.ends = ends;
        this.closes = closes != null && closes.isBefore(ends.minusDays(1)) ? closes : null;
        this.topUp = topUp;
        cash.forEach((ledger, floor) -> this.cash.add(new CashSource(ledger.copy(), floor)));
        investments.forEach(ledger -> this.investments.add(new InvestmentSource(ledger.copy())));
        loanLedgers.forEach(ledger -> {
            var copy = ledger.copy();
            this.loans.add(copy);
            this.loansById.put(copy.account().getId(), copy);
        });
        var held = new LinkedHashMap<AccountId, Set<PartyId>>();
        this.investments.forEach(i -> held.put(i.id(), Set.of(id)));
        properties = new PropertyTrades(held, Set.of());
        this.trades = trades;
        this.publisher = trades;
        this.investments.forEach(i -> properties.opened(i.id(), i.ledger.portfolio(), opened));
        accounts.addAll(this.cash);
        accounts.addAll(this.investments);
        ledgers = accounts.stream().map(source -> source.ledger).toList();
        accounts.forEach(source -> {
            byId.put(source.id(), source);
            allSources.put(source.id(), source);
        });
        cashFlowAccount = this.cash.stream()
                .filter(c -> c.id().equals(cashFlowAccountId))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No cash-flow account " + cashFlowAccountId));
        payer = cashFlowAccount;
        cursor = opened;
        booked = new CorporateBookedFlows(id);
        this.debtBook.startTaxYear(taxYear);
        this.debtBook.drawdownSources(this::investmentBalance, booked).forEach(source -> {
            debtSources.add(source);
            allSources.put(source.id(), source);
        });
        this.funding = funding;
        chain = new FundingChain(this, funding, NO_OWNER, FundingChain.Limits.NONE);
        growth = new AccountGrowth<>(market, new GrowthFlows());
        anyRocSecurity = hasRocSecurityToPool(this.investments);
        investmentPortfolios = anyRocSecurity
                ? this.investments.stream().map(i -> i.ledger.portfolio()).toList()
                : List.of();
        this.market = market;
    }

    /** A copy to run on apart from it, the shared trade record read as it is (it writes it only as it publishes). */
    private CorporateYearRun(CorporateYearRun other, boolean quoteOnly) {
        id = other.id;
        taxYear = other.taxYear;
        opened = other.opened;
        debtBook = other.debtBook.copy();
        closedDebts = other.closedDebts;
        costAdded = other.costAdded;
        costHeld = other.costHeld;
        beforeOpening = other.beforeOpening;
        year = other.year;
        ends = other.ends;
        closes = other.closes;
        topUp = other.topUp;
        other.cash.forEach(c -> cash.add(new CashSource(c.ledger.copy(), c.floor)));
        other.investments.forEach(i -> investments.add(new InvestmentSource(i.ledger.copy())));
        other.loans.forEach(ledger -> {
            var copy = ledger.copy();
            loans.add(copy);
            loansById.put(copy.account().getId(), copy);
        });
        properties = other.properties.copy();
        trades = other.trades;
        publisher = null;
        accounts.addAll(cash);
        accounts.addAll(investments);
        ledgers = accounts.stream().map(source -> source.ledger).toList();
        accounts.forEach(source -> {
            byId.put(source.id(), source);
            allSources.put(source.id(), source);
        });
        cashFlowAccount = cash.get(other.cash.indexOf(other.cashFlowAccount));
        payer = cash.get(other.cash.indexOf(other.payer));
        cursor = other.cursor;
        booked = quoteOnly ? other.booked.copyForQuote() : other.booked.copy();
        debtBook.drawdownSources(this::investmentBalance, booked).forEach(source -> {
            debtSources.add(source);
            allSources.put(source.id(), source);
        });
        funding = other.funding;
        chain = new FundingChain(this, funding, NO_OWNER, FundingChain.Limits.NONE);
        growth = new AccountGrowth<>(other.market, new GrowthFlows());
        anyRocSecurity = other.anyRocSecurity;
        investmentPortfolios = anyRocSecurity
                ? investments.stream().map(i -> i.ledger.portfolio()).toList()
                : List.of();
        market = other.market;
        unpaidDividends = other.unpaidDividends;
        partIIIPaid = other.partIIIPaid;
        partIIIShortfall = other.partIIIShortfall;
        gainsBeforeStart.putAll(other.gainsBeforeStart);
        declaredLeft = other.declaredLeft;
        declaredPaid = other.declaredPaid;
        paymentRooms.addAll(other.paymentRooms);
        inTrust = other.inTrust;
        heldForTheCrown = other.heldForTheCrown;
        crownShare = other.crownShare;
        statute = other.statute;
        closingDay = other.closingDay;
        interCorporateClosingOwed = other.interCorporateClosingOwed;
        lifecycle = other.lifecycle instanceof Running running ? running.copy() : other.lifecycle;
        drawingAhead = other.drawingAhead;
        // Set only as the year closes, so none on a copy taken while it runs.
        standing = other.standing;
        realizedBeforeClosing = other.realizedBeforeClosing;
        costPending.putAll(other.costPending);
    }

    /** A copy of the run as it stands, to apply more days to apart from it. */
    CorporateYearRun copy() {
        return new CorporateYearRun(this, false);
    }

    /** A lightweight copy for CDA quoting, skipping non-CDA booked totals. */
    CorporateYearRun copyForQuote() {
        return new CorporateYearRun(this, true);
    }

    /**
     * Its dividends and salaries paid in its taxation year that includes the plan's start, before the start: paid from
     * what its opening reflects, so no cash moves, but they're its year's, on its return as any (ITA s. 129(1):
     * "taxable dividends paid by the corporation [...] in the year"; the GRIP's and CDA's, s. 89(1), 83(2); its wages
     * with its employer CPP and EI, s. 9, its taxation year its fiscal period, s. 249(1)(a)).
     */
    void paidBeforeStart(List<CorporateFlow.Scheduled> paid) {
        paid.forEach(booked::book);
    }

    /**
     * What its business earned and spent in its start year before the plan's start, by tax character: its year's (s.
     * 9, 249(1)), on its return, with no money moving (its opening holds what they left).
     */
    void beforeStart(BusinessAccruals.BeforeStart before) {
        booked.beforeStart(before);
    }

    /**
     * What its accounts earned in its start year before the plan's start, as the year's slips have it: its year's
     * investment income, on its return as any (its capital gains in the CDA from the day before the start, the slips
     * giving no day), with no money moving (its opening holds it).
     */
    void slipsBeforeStart(Map<AccountId, SlipsBeforeStart> slips, LocalDate dayBefore) {
        slips.forEach((account, slip) -> {
            slip.bookTo(account, booked.earnings());
            if (slip.capitalGains().isPositive()) {
                gainsBeforeStart.merge(dayBefore, slip.capitalGains(), Money::plus);
            }
        });
    }

    /** The capital gains its accounts' slips before the plan's start hold, on the day before it (CDA days). */
    SortedMap<LocalDate, Money> gainsBeforeStart() {
        return Collections.unmodifiableSortedMap(gainsBeforeStart);
    }

    /** Its whole year's flows, in the order they're applied: {@link #start}, then {@link #finish}. */
    void run(List<CorporateFlow> flows) {
        start(flows);
        finish();
    }

    TaxYear taxYear() {
        return taxYear;
    }

    /**
     * Takes the year's flows, in the order they're applied, without applying any: {@link #advanceTo} applies the days
     * before a day, {@link #finish} the rest. A day draws ahead over the days given here (TopUp).
     */
    void start(List<CorporateFlow> flows) {
        if (!(lifecycle instanceof NotStarted)) {
            throw new IllegalStateException("The year's flows were given once already");
        }
        var withDebts = withDebtEvents(flows);
        MoneyFlow.requireInRun(withDebts, this::inRun);
        var byDay = byDay(withDebts);
        lifecycle = new Running(byDay, dayDates(byDay), 0);
    }

    private static List<LocalDate> dayDates(List<List<CorporateFlow>> byDay) {
        var result = new ArrayList<LocalDate>(byDay.size());
        for (int i = 0; i < byDay.size(); i++) {
            result.add(byDay.get(i).getFirst().date());
        }
        return result;
    }

    private List<CorporateFlow> withDebtEvents(List<CorporateFlow> flows) {
        if (debtBook.isEmpty()) {
            return flows;
        }
        var extra = debtBook.scheduledEvents(taxYear, opened, ends);
        if (extra.isEmpty()) {
            return flows;
        }
        var combined = new ArrayList<CorporateFlow>(flows.size() + extra.size());
        combined.addAll(flows);
        combined.addAll(extra);
        combined.sort(CorporateFlow.ON_THE_DAY);
        return combined;
    }

    /**
     * Takes the year's flows again in place of those {@link #start} took, once the days already applied are known to be
     * the same in them: each applied day's flows equal, in order, and no day before the last applied added; and what
     * an applied day drew ahead for the days after it not yet applied (a MONTHLY top-up's month, TopUp.aheadUntil) the
     * same of them. Returns whether they were; where not, the run is left as it was.
     */
    boolean replan(List<CorporateFlow> flows) {
        var running = switch (lifecycle) {
            case NotStarted _ -> throw new IllegalStateException("The year's flows aren't given yet");
            case Finished _ -> null;
            case Running r -> r;
        };
        if (running == null) {
            return false;
        }
        var given = running.days;
        var byDay = byDay(withDebtEvents(flows));
        if (byDay.size() < running.next) {
            return false;
        }
        for (int i = 0; i < running.next; i++) {
            if (!byDay.get(i).equals(given.get(i))) {
                return false;
            }
        }
        // A DAILY top-up draws for its own day alone.
        var newDates = dayDates(byDay);
        if (running.next > 0 && topUp != TopUp.DAILY) {
            if (!drawnFor(given.subList(running.next, drawnAheadUntil(running.dates, running.next - 1)))
                    .equals(drawnFor(byDay.subList(running.next, drawnAheadUntil(newDates, running.next - 1))))) {
                return false;
            }
        }
        MoneyFlow.requireInRun(flows, this::inRun);
        running.days = byDay;
        running.dates = newDates;
        return true;
    }

    /** Whether a single flow on {@code day} can be added without re-planning the whole year or changing prior draws. */
    boolean canAddOnDay(LocalDate day) {
        return lifecycle instanceof Running running
                && inRun(day)
                && (running.next == 0 || (running.dates.get(running.next - 1).isBefore(day) && topUp == TopUp.DAILY));
    }

    /** Whether {@code day} currently has no planned flows in this run. */
    boolean hasNoFlowsOn(LocalDate day) {
        return !(lifecycle instanceof Running running) || Collections.binarySearch(running.dates, day) < 0;
    }

    /**
     * Whether {@code day} uses {@link TopUp#DAILY}, has no complex flows (Part III tax, transfer, dynamic debt,
     * expense, estate redemption) and no declared-dividend cap, so paying a strategy dividend within
     * {@link #cashFlowSurplus()} cannot alter CDA.
     */
    boolean hasSimpleDayForCda(LocalDate day) {
        if (topUp != TopUp.DAILY || !(lifecycle instanceof Running running) || declaredLeft != null) {
            return false;
        }
        int pos = Collections.binarySearch(running.dates, day);
        if (pos < 0) {
            return true;
        }
        for (var flow : running.days.get(pos)) {
            if (flow instanceof CorporateFlow.PartIIITax
                    || flow instanceof CorporateFlow.Transfer
                    || flow instanceof CorporateFlow.DynamicDebtEvent
                    || flow instanceof CorporateFlow.Expense
                    || flow instanceof CorporateFlow.EstateRedemption) {
                return false;
            }
        }
        return true;
    }

    /** Cash in the cash-flow account above its floor: immediately available without selling investments. */
    Money cashFlowSurplus() {
        return cashFlowAccount.ledger.balance().minus(cashFlowAccount.floor).atLeastZero();
    }

    /**
     * Inserts a single flow on {@code day} (empty or already holding flows), avoiding full-year re-grouping in
     * {@link #replan}.
     */
    void addFlowOnDay(LocalDate day, CorporateFlow flow) {
        if (!(lifecycle instanceof Running running)) {
            throw new IllegalStateException(
                    lifecycle instanceof NotStarted ? "The year's flows aren't given yet" : "The year has finished");
        }
        var given = running.days;
        int pos = Collections.binarySearch(running.dates, day);
        if (pos >= 0) {
            var existing = given.get(pos);
            var updated = new ArrayList<CorporateFlow>(existing.size() + 1);
            updated.addAll(existing);
            updated.add(flow);
            updated.sort(CorporateFlow.ON_THE_DAY);
            var newDays = new ArrayList<>(given);
            newDays.set(pos, updated);
            running.days = newDays;
            return;
        }
        int insert = -pos - 1;
        var newDays = new ArrayList<List<CorporateFlow>>(given.size() + 1);
        newDays.addAll(given);
        newDays.add(insert, List.of(flow));
        var newDates = new ArrayList<LocalDate>(running.dates.size() + 1);
        newDates.addAll(running.dates);
        newDates.add(insert, day);
        running.days = newDays;
        running.dates = newDates;
    }

    /** Whether a flow's date falls in this run (including a one-day wind-up year where {@code opened == ends}). */
    private boolean inRun(LocalDate date) {
        return date.isAfter(beforeOpening)
                && (date.isBefore(ends) || (date.equals(ends) && ends.equals(beforeOpening.plusDays(1))));
    }

    /**
     * The end (exclusive) of the days the draw ahead the {@code k}th was drawn for with covers: the {@code k}th's next
     * where none covers a day after it.
     */
    private int drawnAheadUntil(List<LocalDate> dates, int k) {
        int first = k;
        while (first > 0 && topUp.aheadUntil(dates, first) == first) {
            first--;
        }
        return Math.max(k + 1, topUp.aheadUntil(dates, first));
    }

    /** What these days take from the cash-flow account that a draw ahead funds. */
    private Money drawnFor(List<List<CorporateFlow>> days) {
        return days.stream()
                .flatMap(List::stream)
                .map(flow -> flow.fromCashFlowAccount(cashFlowAccount.id(), id))
                .collect(Money.summing());
    }

    private static List<List<CorporateFlow>> byDay(List<CorporateFlow> flows) {
        var byDay = new ArrayList<List<CorporateFlow>>();
        for (int i = 0; i < flows.size(); ) {
            var date = flows.get(i).date();
            int end = i;
            while (end < flows.size() && flows.get(end).date().equals(date)) {
                end++;
            }
            byDay.add(flows.subList(i, end));
            i = end;
        }
        return byDay;
    }

    /**
     * Applies the days given to {@link #start} that come before {@code day}, in order, each grown to and drawn ahead
     * for as its turn comes, its closing day's sale where that falls before one of them; nothing on or after it.
     */
    void advanceTo(LocalDate day) {
        var running = switch (lifecycle) {
            case NotStarted _ -> throw new IllegalStateException("The year's flows aren't given yet");
            case Finished _ -> throw new IllegalStateException("The year has finished");
            case Running r -> r;
        };
        var given = running.days;
        while (running.next < given.size() && running.dates.get(running.next).isBefore(day)) {
            var date = running.dates.get(running.next);
            if (closes != null && date.isAfter(closes)) {
                addCosts(closes.plusDays(1));
                sellAtClosing();
            }
            addCosts(date);
            if (date.isAfter(cursor)) {
                growUntil(date);
                cursor = date;
            }
            drawAhead(given.subList(running.next, topUp.aheadUntil(running.dates, running.next)));
            applyDay(date, given.get(running.next));
            running.next++;
        }
    }

    /** Applies the days left, then its closing day's sale, and grows it to its run's end. */
    void finish() {
        advanceTo(LocalDate.MAX);
        if (closes != null) {
            addCosts(closes.plusDays(1));
            sellAtClosing();
        }
        addCosts(ends);
        growUntil(ends);
        cursor = ends.minusDays(1);
        closedDebts = debtBook.finishYear(cursor, closes != null || closingDay != null, this, this::investmentBalance);
        lifecycle = Finished.INSTANCE;
    }

    /** Advances account growth through {@code day} (without moving past {@link #closes}) for intraday valuation. */
    void growTo(LocalDate day) {
        if (day.isAfter(cursor)) {
            addCosts(day);
            growUntil(day);
            cursor = closes != null && day.isAfter(closes) ? closes : day;
        }
    }

    /**
     * Grows its accounts from the cursor to {@code until}, but not past the end of its closing day, the last of the
     * corporation: nothing grows after it, its tax settled and its cash paid up on December 31 as they stand then.
     */
    private void growUntil(LocalDate until) {
        LocalDate last = closes == null || until.isBefore(closes.plusDays(1)) ? until : closes.plusDays(1);
        if (last.isAfter(cursor)) {
            grow(cursor, last);
        }
    }

    /**
     * What's added to its cost bases by the end of each day before {@code day}, to the holdings held then; one not held
     * is none (the substitute is what's owned at the period's end, s. 54 "superficial loss" (b)).
     */
    private void addCosts(LocalDate day) {
        var due = costPending.headMap(day);
        due.values()
                .forEach(added -> added.forEach((held, amount) -> investments.stream()
                        .filter(i -> i.id().equals(held.account()))
                        .forEach(i -> i.ledger.portfolio().addToCostBase(held::holds, amount))));
        due.clear();
    }

    /** Once, at the end of its closing day: what it holds sold then. */
    private void sellAtClosing() {
        var day = requireNonNull(closes);
        if (!cursor.isAfter(day)
                && investments.stream().anyMatch(i -> i.drawable().isPositive())) {
            grow(cursor, day.plusDays(1));
            cursor = day.plusDays(1);
            for (var investment : investments) {
                investment.sell(investment.drawable(), day, FlowOrigin.MANDATORY);
            }
        }
    }

    /** A transfer worked out on its day isn't known ahead: its own day draws for it. */
    private void drawAhead(List<List<CorporateFlow>> days) {
        if (days.isEmpty()) {
            return;
        }
        Money need = drawnFor(days).minus(cashFlowAccount.drawable());
        if (need.isPositive()) {
            drawingAhead = true;
            chain.drawAhead(need, days.getFirst().getFirst().date());
            drawingAhead = false;
        }
    }

    /**
     * A loss harvested as far as it offsets its capital gains of the year; each sale at its average cost of the
     * security over its accounts (s. 47(1)).
     */
    void realizeGains(Factor yearFactor, LossHarvesting lossHarvesting) {
        YearEndTrades.run(new Trades(), cursor, market, yearFactor, lossHarvesting);
    }

    private final class Trades
            implements YearEndTrades.Books<InvestmentSource>, YearEndTrades.HarvestRoom<InvestmentSource> {

        private Money unused = Money.ZERO;

        @Override
        public List<InvestmentSource> accounts() {
            return investments;
        }

        @Override
        public Optional<RealizeGains> findGainsToRealize(InvestmentSource investment) {
            return investment.ledger.account().findGainsToRealize();
        }

        @Override
        public void rebalance(InvestmentSource investment) {
            averageIdenticalBeforeSale(investment);
            var before = holdings(investment);
            Money gain = investment.ledger.portfolio().rebalance();
            traded(investment, before, cursor);
            realized(investment.id(), gain, GainSource.REBALANCED, cursor, GainSource.REBALANCED.origin());
        }

        @Override
        public void averageIdentical(InvestmentSource investment) {
            averageIdenticalBeforeSale(investment);
        }

        @Override
        public void realize(InvestmentSource investment, Function<Portfolio, Money> sale) {
            // Booked as trades, as the household's: each property's units sold and bought back at once (a disposition
            // the superficial and suspended loss tests read, and an acquisition).
            var before = holdings(investment);
            Money gain = sale.apply(investment.ledger.portfolio());
            if (!before.isEmpty()) {
                properties.realizedInPlace(investment.id(), investment.ledger.portfolio(), before, cursor);
            }
            realized(investment.id(), gain, GainSource.ON_PURPOSE, cursor, GainSource.ON_PURPOSE.origin());
        }

        @Override
        public Money harvest(InvestmentSource investment, Function<Portfolio, Money> sale) {
            averageIdenticalBeforeSale(investment);
            // Booked as trades, the units sold and the similar fund bought (a different property), so an affiliated
            // purchase of what was sold within 30 days suspends the loss (s. 40(3.3), (3.4)).
            var before = holdings(investment);
            Money loss = sale.apply(investment.ledger.portfolio());
            traded(investment, before, cursor);
            realized(investment.id(), loss, GainSource.LOSS_HARVESTED, cursor, GainSource.LOSS_HARVESTED.origin());
            return loss;
        }

        @Override
        public boolean holdsSwitchedFund(InvestmentSource investment) {
            return investment.ledger.portfolio().anySwitched();
        }

        @Override
        public YearEndTrades.HarvestRoom<InvestmentSource> harvestRoom() {
            var earnings = booked.earnings();
            Money trustGains = Money.ZERO;
            for (var flow : booked.fromTrustInvestments()) {
                if (flow.character() == TaxCharacter.TRUST_CAPITAL_GAIN) {
                    trustGains = trustGains.plus(flow.amount());
                }
            }
            unused = investments.stream()
                    .map(i -> earnings.capitalGains(i.id()))
                    .collect(Money.summing())
                    .plus(booked.realEstateCapitalGains())
                    .plus(booked.sharesGains())
                    .plus(trustGains);
            return this;
        }

        @Override
        public Optional<Money> findRoom(InvestmentSource investment) {
            return Optional.of(unused);
        }

        @Override
        public void harvested(InvestmentSource investment, Money loss) {
            unused = unused.plus(loss);
        }
    }

    /**
     * s. 47(1); each property's pool as it stands then kept with its trades, what each sale after it is the share of
     * when an addition to its cost base is found once the year has closed (s. 53(1)(f), PropertyTrades.costMoved).
     */
    private void averageIdenticalBeforeSale(InvestmentSource from) {
        if (from.ledger.portfolio().holdsSecurities()) {
            Portfolio.averageIdentical(
                    investments.stream().map(i -> i.ledger.portfolio()).toList());
        }
        var everyAccount = new LinkedHashMap<PropertyTrades.Held, PropertyTrades.Position>();
        investments.forEach(i -> everyAccount.putAll(holdings(i)));
        properties.poolBefore(everyAccount);
    }

    void close(Money settled) {
        // Closing on its run's last day, it stood till that day's end as it was (s. 70(5)(a)); closing before it, its
        // closing day's sale is done.
        standing = closes == null ? standing() : null;
        for (var investment : investments) {
            investment.sell(investment.drawable(), cursor, FlowOrigin.MANDATORY);
        }
        if (!settled.isZero()) {
            applyDay(
                    cursor,
                    List.of(CorporateFlow.TaxBalance.builder()
                            .date(cursor)
                            .amount(settled)
                            .corporationId(id)
                            .build()));
        }
    }

    /** Closing at its run's end: what it held and its year's capital gains then, before {@link #close} sold it. */
    private CorporationsYear.BeforeClosing.BeforeClosingBuilder standing() {
        realizedBeforeClosing = booked().earnings().realized();
        return CorporationsYear.BeforeClosing.builder()
                .investments(
                        investments.stream().map(InvestmentSource::drawable).collect(Money.summing()))
                .investmentsCostBase(investments.stream()
                        .map(i -> i.ledger.portfolio().costBase())
                        .collect(Money.summing()))
                .capitalGains(capitalGainsOrLossesWithoutT5().plus(booked().realEstateCapitalGains()))
                .schedule6(schedule6());
    }

    /** Whether it closed at its run's end, its closing on the year's last day ({@link #beforeClosing} gives one). */
    boolean closedAtItsEnd() {
        return standing != null;
    }

    /**
     * Closed at its run's end (its closing on the year's last day), its year as it stood at the end of that day before
     * its closing sold what it held, with {@code paidUp}, what it then paid up to each corporate holder, and {@code
     * holdersSharesGains}, each of those holders' gains on shares of the year as booked; none: it didn't close so.
     */
    CorporationsYear.@Nullable BeforeClosing beforeClosing(
            Map<CorporationId, List<CorporateFlow>> paidUp, Map<CorporationId, Money> holdersSharesGains) {
        var stood = standing;
        if (stood == null) {
            return null;
        }
        return stood.day(cursor)
                .gainOnSale(booked().earnings().realized().minus(realizedBeforeClosing))
                .paidUp(paidUp)
                .holdersSharesGains(holdersSharesGains)
                .build();
    }

    Money cashLeft() {
        return cash.stream().map(c -> c.ledger.balance()).collect(Money.summing());
    }

    void repayLoansAtClosing(List<CorporateFlow> repayments) {
        for (var source : cash) {
            Money balance = source.ledger.balance();
            if (source != cashFlowAccount && balance.isPositive()) {
                move(source, cashFlowAccount, balance, cursor, FlowOrigin.MANDATORY);
            }
        }
        for (var repayment : repayments) {
            booked.book(repayment);
            if (repayment instanceof CorporateFlow.LoanRepayment r) {
                getRequired(loansById, r.loanAccountId()).debit(r.amount());
            }
            Money paid = repayment.cashMoved().negate();
            if (paid.isPositive()) {
                cashFlowAccount.ledger.debit(paid);
                withdrew(cashFlowAccount, paid, repayment.date(), repayment.origin());
            }
        }
    }

    void payUp(List<CorporateFlow> dividends) {
        for (var source : cash) {
            Money balance = source.ledger.balance();
            if (source != cashFlowAccount && balance.isPositive()) {
                move(source, cashFlowAccount, balance, cursor, FlowOrigin.MANDATORY);
            }
        }
        for (var dividend : dividends) {
            booked.book(dividend);
            Money paid = dividend.cashMoved().negate();
            if (paid.isPositive()) {
                cashFlowAccount.ledger.debit(paid);
                withdrew(cashFlowAccount, paid, dividend.date(), FlowOrigin.MANDATORY);
            }
        }
    }

    /** Each payment's withdrawal from the cash-flow account is booked once the day is funded. */
    private void applyDay(LocalDate date, List<CorporateFlow> flows) {
        List<CorporateFlow> dayFlows = flows;
        List<CorporateFlow> partIIIFlows = List.of();
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.PartIIITax) {
                dayFlows = flows.stream()
                        .filter(f -> !(f instanceof CorporateFlow.PartIIITax))
                        .toList();
                partIIIFlows = flows.stream()
                        .filter(CorporateFlow.PartIIITax.class::isInstance)
                        .toList();
                break;
            }
        }
        applyDayFlows(date, dayFlows);
        if (!partIIIFlows.isEmpty()) {
            Money before = chain.shortfall();
            Money demanded = partIIIFlows.stream().map(CorporateFlow::amount).collect(Money.summing());
            applyDayFlows(date, partIIIFlows);
            Money shortDelta = chain.shortfall().minus(before);
            partIIIShortfall = partIIIShortfall.plus(shortDelta);
            partIIIPaid = partIIIPaid.plus(demanded.minus(shortDelta).atLeastZero());
        }
    }

    private void applyDayFlows(LocalDate date, List<CorporateFlow> flows) {
        if (flows.isEmpty()) {
            return;
        }
        var paid = new ArrayList<Paid>();
        var payments = electedPayments(flows);
        Set<List<CorporateFlow.Dividend>> declared =
                payments.isEmpty() ? Set.of() : Collections.newSetFromMap(new IdentityHashMap<>());
        chain.day(
                date,
                funds -> flows.forEach(flow -> {
                    var payment = flow instanceof CorporateFlow.Dividend d ? payments.get(d) : null;
                    if (payment == null) {
                        flow.applyTo(this, funds, paid);
                    } else if (declared.add(payment)) {
                        declare(payment, funds, paid);
                    }
                }));
        if (paid.isEmpty()) {
            return;
        }
        // A pay's withholdings stay in its cash until remitted, held in trust for the Crown (ITA s. 227(4)), and the
        // employer's share and payroll tax instalments with them, debts due to the Crown, which a corporations
        // statute's preference for wages doesn't reach (docs/model/shares-at-death.md): a payment to a person is paid
        // only as far as what's free covers all of it, the day's payments taking what was free before them (with the
        // day's receipts) in order, a remittance from the trust. After its closing day, in its winding-up, what it
        // owes the Crown for the year is held too.
        boolean wound = closes != null && date.isAfter(closes);
        boolean atClosing = closingDay != null && !date.isBefore(closingDay);
        Money free = Money.ZERO;
        for (int i = 0; i < cash.size(); i++) {
            free = free.plus(cash.get(i).ledger.balance().atLeastZero());
        }
        for (int i = 0; i < investments.size(); i++) {
            free = free.plus(investments.get(i).drawable());
        }
        for (int i = 0; i < paid.size(); i++) {
            free = free.plus(paid.get(i).amount);
        }
        free = free.minus(inTrust).minus(wound ? heldForTheCrown : Money.ZERO);
        var closingPayrollRooms = atClosing
                ? closingWageRooms(
                        free.minus(wound ? Money.ZERO : heldForTheCrown).atLeastZero(), paid)
                : Map.<Paid, Money>of();
        for (var p : paid) {
            if (p.incomeId != null) {
                Money closingRoom = closingPayrollRooms.get(p);
                Money room;
                if (closingRoom != null) {
                    room = closingRoom;
                } else {
                    // No more than the run funded either (a declared dividend held to its limit).
                    // What the run funded of it bounds it only when it didn't fund all it asked.
                    Money funded = p.amount.plus(p.held);
                    Money baseFree = atClosing && p.payroll != null
                            ? free.minus(wound ? Money.ZERO : heldForTheCrown).atLeastZero()
                            : free.atLeastZero();
                    room = funded.isLessThan(p.due) ? baseFree.min(funded) : baseFree;
                    if ((wound || (atClosing && p.payroll != null)) && crownShare.isPositive()) {
                        // Each dollar more or less it pays moves the year's tax held the other way by the share.
                        room = p.due.plus(room.minus(p.due)
                                        .dividedBy(crownShare.complement())
                                        .toMoney(Precision.CENTS, RoundingMode.DOWN))
                                .atLeastZero();
                    }
                }
                paidToPerson(p.incomeId, date, p.due, room);
                free = free.minus(p.due.min(room));
            } else {
                free = free.minus(p.amount.minus(p.released));
            }
            inTrust = inTrust.minus(p.released).plus(p.held).atLeastZero();
        }
        paid.forEach(p -> {
            // A declared dividend (or inter-corporate loan flow) is paid to the cent, rounded down when its funds
            // fall short: what the chain moved past the cent stays in the account.
            Money amount = p.dividends.isEmpty() && p.interCorporateLoan == null
                    ? p.amount
                    : p.amount.roundedTo(Money.CENT, RoundingMode.DOWN);
            Money back = p.amount.minus(amount);
            if (back.isPositive()) {
                cashFlowAccount.ledger.credit(back);
            }
            if (p.interCorporateLoan != null && amount.isPositive()) {
                booked.book(withAmount(p.interCorporateLoan, amount));
            }
            payDividends(p.dividends, amount);
            withdrew(cashFlowAccount, amount, date, p.origin);
        });
    }

    /**
     * Each declared dividend's part its payer elects to pay as non-eligible with its rest, both its flows: one payment,
     * paid as far as it can be and then split by what's paid (payDividends), its rest first. An eligible dividend's
     * elected part (s. 185.1(2)) follows its eligible rest; a capital dividend's separate part (s. 184(3)) its capital
     * rest. A flow of no such pair isn't in it.
     */
    private Map<CorporateFlow.Dividend, List<CorporateFlow.Dividend>> electedPayments(List<CorporateFlow> flows) {
        boolean anyElected = false;
        for (int i = 0; i < flows.size(); i++) {
            if (flows.get(i) instanceof CorporateFlow.Dividend d && (d.elected() || d.separate())) {
                anyElected = true;
                break;
            }
        }
        if (!anyElected) {
            return Map.of();
        }
        var payments = new IdentityHashMap<CorporateFlow.Dividend, List<CorporateFlow.Dividend>>();
        var rests = new ArrayList<CorporateFlow.Dividend>();
        var electedParts = new ArrayList<CorporateFlow.Dividend>();
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.Dividend d && declares(d)) {
                if (d.elected() || d.separate()) {
                    electedParts.add(d);
                } else if (d.type() != DividendType.NON_ELIGIBLE) {
                    rests.add(d);
                }
            }
        }
        for (var elected : electedParts) {
            var restType = elected.separate() ? DividendType.CAPITAL : DividendType.ELIGIBLE;
            rests.stream()
                    .filter(rest ->
                            rest.type() == restType && !payments.containsKey(rest) && samePayment(rest, elected))
                    .findFirst()
                    .ifPresent(rest -> {
                        var payment = List.of(rest, elected);
                        payments.put(elected, payment);
                        payments.put(rest, payment);
                    });
        }
        return payments;
    }

    private boolean declares(CorporateFlow.Dividend d) {
        return id.equals(d.corporationId()) && (d.recipientId() != null || d.incomeId() != null);
    }

    private static boolean samePayment(CorporateFlow.Dividend rest, CorporateFlow.Dividend elected) {
        return rest.date().equals(elected.date())
                && rest.origin() == elected.origin()
                && Objects.equals(rest.recipientId(), elected.recipientId())
                && Objects.equals(rest.holderId(), elected.holderId())
                && Objects.equals(rest.incomeId(), elected.incomeId())
                && Objects.equals(rest.shareClassId(), elected.shareClassId());
    }

    /**
     * A payment's flows split what's paid of it. An eligible dividend's elected part and rest each take their share of
     * it, the rest what rounding leaves: each eligible dividend paid elects its share of the excess (s. 89(1)
     * "excessive eligible dividend designation" (a)). A capital dividend's rest, the CDA it was found to have that day,
     * takes what's paid up to it and its separate part the rest: the dividend is a capital dividend only as far as the
     * CDA immediately before it became payable (s. 83(2)), its excess a separate taxable dividend (s. 184(3)(c)).
     */
    private void payDividends(List<CorporateFlow.Dividend> parts, Money paid) {
        if (parts.size() < 2) {
            parts.forEach(d -> payDividend(d, paid));
            return;
        }
        var rest = parts.getFirst();
        var elected = parts.getLast();
        Money electedPaid = rest.type() == DividendType.CAPITAL
                ? paid.minus(paid.min(rest.amount()))
                : paid.proRata(elected.amount(), rest.amount().plus(elected.amount()))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        payDividend(elected, electedPaid);
        payDividend(rest, paid.minus(electedPaid));
    }

    /** due less held is what it moves today; held stays in its cash (a pay's remittances). */
    @RequiredArgsConstructor
    static final class Paid {

        private final FlowOrigin origin;
        private final Money due;
        private final Money held;
        private final Money released;

        /** A declared dividend's flows (its rest and its elected part, or the one); none for any other payment. */
        private final List<CorporateFlow.Dividend> dividends;

        private final @Nullable IncomeId incomeId;
        private final @Nullable CorporateFlow interCorporateLoan;
        private final CorporateFlow.@Nullable Payroll payroll;
        private Money amount = Money.ZERO;
    }

    /**
     * On a winding-up with ordinary creditors (shareholder and inter-corporate loans), allocates available funds after
     * Crown claims among unpaid employee wages according to the province's corporations statute: priority wages (up to
     * the statute's wage-priority cap) ahead of ordinary creditors, with any residue ranking rateably with ordinary
     * creditors.
     */
    private Map<Paid, Money> closingWageRooms(Money available, List<Paid> paid) {
        if (statute == null) {
            return Map.of();
        }
        Money ordinaryCreditors = shareholderLoansBalance().plus(interCorporateClosingOwed);
        if (!ordinaryCreditors.isPositive()) {
            return Map.of();
        }
        var payrolls = paid.stream().filter(p -> p.payroll != null).toList();
        if (payrolls.isEmpty()) {
            return Map.of();
        }
        var priorityByPay = new IdentityHashMap<Paid, Money>();
        var residueByPay = new IdentityHashMap<Paid, Money>();
        Money totalPriority = Money.ZERO;
        Money totalResidue = Money.ZERO;
        for (var p : payrolls) {
            var payroll = requireNonNull(p.payroll);
            Money claimGross = payroll.claimGross() != null ? payroll.claimGross() : payroll.gross();
            Money priorityGross = payroll.annualWage() != null
                    ? statute.windingUpPriorityWages(payroll.annualWage()).min(claimGross)
                    : claimGross;
            Money residueGross = claimGross.minus(priorityGross).atLeastZero();
            Money priorityDue = payroll.gross().isPositive()
                    ? p.due.proRata(priorityGross, payroll.gross()).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : priorityGross;
            Money residueDue = payroll.gross().isPositive()
                    ? p.due.proRata(residueGross, payroll.gross()).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    : residueGross;
            priorityByPay.put(p, priorityDue);
            residueByPay.put(p, residueDue);
            totalPriority = totalPriority.plus(priorityDue);
            totalResidue = totalResidue.plus(residueDue);
        }
        Money totalNeeded = totalPriority.plus(totalResidue).plus(ordinaryCreditors);
        var rooms = new IdentityHashMap<Paid, Money>();
        if (available.compareTo(totalPriority) <= 0) {
            for (var p : payrolls) {
                Money priorityDue = getRequired(priorityByPay, p);
                Money share = totalPriority.isPositive()
                        ? available.proRata(priorityDue, totalPriority).toMoney(Precision.CENTS, RoundingMode.DOWN)
                        : Money.ZERO;
                if (crownShare.isPositive()) {
                    share = p.due.plus(share.minus(p.due)
                                    .dividedBy(crownShare.complement())
                                    .toMoney(Precision.CENTS, RoundingMode.DOWN))
                            .atLeastZero();
                }
                rooms.put(p, share);
            }
        } else if (available.isLessThan(totalNeeded)) {
            Money afterPriority = available.minus(totalPriority);
            Money totalOrdinary = totalResidue.plus(ordinaryCreditors);
            Rate residueShare = totalResidue.shareOf(totalOrdinary);
            Rate feedback = crownShare.times(residueShare);
            for (var p : payrolls) {
                Money priorityDue = getRequired(priorityByPay, p);
                Money residueDue = getRequired(residueByPay, p);
                Money residuePaid = totalOrdinary.isPositive() && residueDue.isPositive()
                        ? afterPriority.proRata(residueDue, totalOrdinary).toMoney(Precision.CENTS, RoundingMode.DOWN)
                        : Money.ZERO;
                Money room = priorityDue.plus(residuePaid);
                if (feedback.isPositive()) {
                    room = p.due.plus(room.minus(p.due)
                                    .dividedBy(feedback.complement())
                                    .toMoney(Precision.CENTS, RoundingMode.DOWN))
                            .atLeastZero();
                }
                rooms.put(p, room);
            }
        } else {
            for (var p : payrolls) {
                rooms.put(p, getRequired(priorityByPay, p).plus(getRequired(residueByPay, p)));
            }
        }
        return rooms;
    }

    private Money shareholderLoansBalance() {
        return loans.stream()
                .map(AccountLedger::balance)
                .filter(Money::isPositive)
                .collect(Money.summing());
    }

    @Override
    public CorporationId id() {
        return id;
    }

    /**
     * A corporation can't pay a dividend it can't afford (its corporations statute's solvency test): what's left isn't
     * a shortfall, it isn't paid.
     */
    @Override
    public void declare(CorporateFlow.Dividend d, FundingChain.Day funds, List<Paid> paid) {
        declare(List.of(d), funds, paid);
    }

    private void declare(List<CorporateFlow.Dividend> parts, FundingChain.Day funds, List<Paid> paid) {
        var d = parts.getFirst();
        Money due = parts.stream().map(CorporateFlow.Dividend::amount).collect(Money.summing());
        var payment = new Paid(d.origin(), due, Money.ZERO, Money.ZERO, parts, d.incomeId(), null, null);
        paid.add(payment);
        Money asked = declaredLeft == null ? due : due.min(declaredLeft).roundedTo(Money.CENT, RoundingMode.DOWN);
        funds.payAsFunded(asked, cashFlowAccount, d.origin(), funded -> payment.amount = payment.amount.plus(funded));
    }

    private void payDividend(CorporateFlow.Dividend d, Money paid) {
        if (paid.isPositive()) {
            booked.book(d.toBuilder().amount(paid).build());
        }
        declaredPaid = declaredPaid.plus(paid);
        if (declaredLeft != null) {
            declaredLeft = declaredLeft.minus(paid).atLeastZero();
        }
        if (d.recipientId() != null) {
            unpaidDividends = unpaidDividends.plus(d.amount().minus(paid).atLeastZero());
        }
    }

    /** What a payment could be paid is told when it isn't exactly what's due: short of it, or with room to spare. */
    private void paidToPerson(IncomeId incomeId, LocalDate date, Money due, Money paid) {
        if (due.isPositive() && !due.minus(paid).isZero()) {
            paymentRooms.add(CorporateYear.PaymentRoom.builder()
                    .incomeId(incomeId)
                    .date(date)
                    .affordableShare(paid.shareOf(due))
                    .build());
        }
    }

    static Money moved(CorporateFlow flow, CorporationId id) {
        if (!id.equals(flow.corporationId())) {
            return flow.findCashReceiver().filter(id::equals).isPresent()
                    ? flow.cashMoved().negate()
                    : Money.ZERO;
        }
        return flow.cashMoved();
    }

    /** An investment sells into the cash-flow account, as for a payment, and the transfer is from there. */
    @Override
    public void transfer(CorporateFlow.Transfer t) {
        var to = account(t.toAccountId());
        var from = account(t.fromAccountId());
        var paying = from.paying();
        payer = paying;
        Money asked = t.findDayAmount()
                .map(day -> day.on(holdings(t.date()), t.fromAccountId(), t.toAccountId()))
                .orElse(t.amount());
        Money moved = chain.transfer(asked, from, to, t.date());
        payer = cashFlowAccount;
        credit(to, moved, t.date());
        if (!moved.isZero() && paying != to) {
            booked.book(t.toBuilder().fromAccountId(paying.id()).amount(moved).build());
        }
    }

    private AmountRule.Holdings holdings(LocalDate date) {
        return new AmountRule.Holdings() {
            @Override
            public Money available(AccountId account) {
                return account(account).offer(date).netOfAll();
            }

            @Override
            public Money drawable(AccountId account) {
                return account(account).offer(date).grossOfAll();
            }

            // A corporation holds no RRIF, LIF or TFSA (@OwnedByCorporation).
            @Override
            public Money minimum(AccountId account) {
                return Money.ZERO;
            }

            @Override
            public Money tfsaRoom(AccountId account) {
                return Money.ZERO;
            }

            @Override
            public Money fhsaRoom(AccountId account) {
                return Money.ZERO;
            }

            @Override
            public Money cesgMaximum(AccountId account, boolean catchUp) {
                return Money.ZERO;
            }

            @Override
            public Money rrspRoom(AccountId account) {
                return Money.ZERO;
            }

            @Override
            public Money rrspNewRoom(AccountId account) {
                return Money.ZERO;
            }
        };
    }

    @Override
    public void cash(CorporateFlow flow, FundingChain.Day funds, List<Paid> paid) {
        booked.book(flow);
        if (flow instanceof CorporateFlow.Expense e && e.loanAccountId() != null) {
            getRequired(loansById, e.loanAccountId()).credit(e.amount());
        } else if (flow instanceof CorporateFlow.LoanRepayment r) {
            getRequired(loansById, r.loanAccountId()).debit(r.amount());
        }
        Money moved = moved(flow, id);
        if (moved.isPositive()) {
            cashFlowAccount.ledger.credit(moved);
            deposited(cashFlowAccount, moved, flow.date(), CorporateFlow.Reason.RECEIVED, flow.origin());
        } else if (moved.isNegative()) {
            Money held = flow.findRemitted().orElse(Money.ZERO);
            var payment = new Paid(
                    flow.origin(),
                    moved.negate().plus(held),
                    held,
                    flow.findRemittance().orElse(Money.ZERO),
                    List.of(),
                    flow.findIncomeId().orElse(null),
                    null,
                    flow instanceof CorporateFlow.Payroll payroll ? payroll : null);
            paid.add(payment);
            funds.pay(
                    moved.negate(),
                    cashFlowAccount,
                    flow.origin(),
                    funded -> payment.amount = payment.amount.plus(funded));
        }
    }

    /**
     * An earlier estate's shares redeemed: its parts booked as paid, and the price paid as one payment, funded as any
     * other; what nothing funds is a shortfall (estateRedemptionsShort).
     */
    @Override
    public void redeemFromEstate(CorporateFlow.EstateRedemption redemption, FundingChain.Day funds, List<Paid> paid) {
        redemption.parts().forEach(booked::book);
        var payment =
                new Paid(redemption.origin(), redemption.amount(), Money.ZERO, Money.ZERO, List.of(), null, null, null);
        paid.add(payment);
        estateRedemptions.put(redemption, payment);
        funds.pay(
                redemption.amount(),
                cashFlowAccount,
                redemption.origin(),
                funded -> payment.amount = payment.amount.plus(funded));
    }

    /** By the earlier estates whose shares it redeemed, what it couldn't pay of the price. */
    Map<PersonId, Money> estateRedemptionsShort() {
        var unpaid = new LinkedHashMap<PersonId, Money>();
        estateRedemptions.forEach((redemption, payment) -> {
            Money left = payment.due.minus(payment.amount);
            if (left.isPositive()) {
                unpaid.merge(redemption.deceasedId(), left, Money::plus);
            }
        });
        return unpaid;
    }

    @Override
    public void loanPayment(CorporateFlow flow, FundingChain.Day funds, List<Paid> paid) {
        if (!id.equals(flow.corporationId())) {
            cash(flow, funds, paid);
            return;
        }
        Money due = flow.cashMoved().negate();
        var payment = new Paid(flow.origin(), due, Money.ZERO, Money.ZERO, List.of(), null, flow, null);
        paid.add(payment);
        funds.pay(due, cashFlowAccount, flow.origin(), funded -> payment.amount = payment.amount.plus(funded));
    }

    private static CorporateFlow withAmount(CorporateFlow flow, Money amount) {
        return switch (flow) {
            case CorporateFlow.InterCorporateLoanAdvance a ->
                a.toBuilder().amount(amount).build();
            case CorporateFlow.InterCorporateLoanRepayment r ->
                r.toBuilder().amount(amount).build();
            case CorporateFlow.InterCorporateLoanInterest i ->
                i.toBuilder().amount(amount).build();
            default -> throw new IllegalStateException("Unexpected inter-corporate loan flow: " + flow);
        };
    }

    /**
     * Donates securities in-kind from the named corporate investment account up to {@code e.amount()} (ITA s.
     * 38(a.1)), funding any shortfall in cash from the cash-flow account. Positive gains go to {@link
     * CorporateFlow.GiftedSecuritiesGain} (0% taxable inclusion, 0 AAII, 100% mid-year CDA addition); capital losses
     * (s. 38(b)) go through ordinary {@link CorporateFlow.RealizedGain}.
     */
    @Override
    public void giftInKind(CorporateFlow.Expense e, FundingChain.Day funds, List<Paid> paid) {
        booked.book(e);
        var source = account(requireNonNull(e.fromAccountId()));
        Money inKind = source instanceof InvestmentSource from
                ? e.amount()
                        .min(source.drawable())
                        .min(from.ledger.portfolio().nonCashValue())
                        .roundedTo(Money.CENT, RoundingMode.FLOOR)
                : Money.ZERO;
        if (inKind.isPositive() && source instanceof InvestmentSource from) {
            averageIdenticalBeforeSale(from);
            var before = holdings(from);
            from.ledger.portfolio().withdrawInKind(inKind);
            var result = properties.giftedInKind(
                    from.id(), from.ledger.portfolio(), before, e.date(), Map.of(id, Rate.ONE), null);
            booked.book(CorporateFlow.Withdrawal.builder()
                    .date(e.date())
                    .amount(inKind)
                    .corporationId(id)
                    .accountId(from.id())
                    .reason(CorporateFlow.Reason.GIFT_IN_KIND)
                    .origin(e.origin())
                    .build());
            if (result.giftedTotal().isPositive()) {
                booked.book(CorporateFlow.GiftedSecuritiesGain.builder()
                        .date(e.date())
                        .amount(result.giftedTotal())
                        .corporationId(id)
                        .accountId(from.id())
                        .origin(e.origin())
                        .build());
            }
            if (!result.ordinaryGains().isZero()) {
                realized(from.id(), result.ordinaryGains(), GainSource.SALE, e.date(), e.origin());
            }
        }
        Money cashRemainder = e.amount().minus(inKind);
        if (cashRemainder.isPositive()) {
            var payment = new Paid(e.origin(), cashRemainder, Money.ZERO, Money.ZERO, List.of(), null, null, null);
            paid.add(payment);
            funds.pay(
                    cashRemainder, cashFlowAccount, e.origin(), funded -> payment.amount = payment.amount.plus(funded));
        }
    }

    /** What other accounts funded passed through it first (each a transfer or a sale's proceeds deposited). */
    private void withdrew(Source from, Money amount, LocalDate date, FlowOrigin origin) {
        if (amount.isPositive()) {
            booked.book(CorporateFlow.Withdrawal.builder()
                    .date(date)
                    .amount(amount)
                    .corporationId(id)
                    .accountId(from.id())
                    .reason(CorporateFlow.Reason.PAYMENT)
                    .origin(origin)
                    .build());
        }
    }

    private void deposited(Source to, Money amount, LocalDate date, CorporateFlow.Reason reason, FlowOrigin origin) {
        booked.book(CorporateFlow.Deposit.builder()
                .date(date)
                .amount(amount)
                .corporationId(id)
                .accountId(to.id())
                .reason(reason)
                .origin(origin)
                .build());
    }

    private void grow(LocalDate from, LocalDate to) {
        if (!from.isBefore(to)) {
            return;
        }
        if (anyRocSecurity) {
            poolBeforeRoc();
        }
        var before = new LinkedHashMap<InvestmentSource, Map<PropertyTrades.Held, PropertyTrades.Position>>();
        investments.forEach(i -> before.put(i, holdings(i)));
        growth.grow(ledgers, cashFlowAccount.ledger, from, to).forEach(booked::book);
        before.forEach((i, held) -> properties.reinvested(i.id(), i.ledger.portfolio(), held, to.minusDays(1)));
    }

    private static boolean hasRocSecurityToPool(List<InvestmentSource> investments) {
        Map<String, Integer> counts = null;
        Set<String> rocSecurities = null;
        for (int a = 0; a < investments.size(); a++) {
            var portfolio = investments.get(a).ledger.portfolio();
            if (!portfolio.holdsSecurities()) {
                continue;
            }
            var holdings = portfolio.investments();
            for (int i = 0; i < holdings.size(); i++) {
                var investment = holdings.get(i);
                var security = investment.findSecurity();
                if (security.isEmpty()) {
                    continue;
                }
                if (counts == null) {
                    counts = new HashMap<>();
                }
                counts.merge(security.get(), 1, Integer::sum);
                if (investment.getYields().getReturnOfCapitalRate().isPositive()) {
                    if (rocSecurities == null) {
                        rocSecurities = new HashSet<>();
                    }
                    rocSecurities.add(security.get());
                }
            }
        }
        if (rocSecurities == null || counts == null) {
            return false;
        }
        for (var security : rocSecurities) {
            if (counts.getOrDefault(security, 0) >= 2) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pools identical securities across the corporation's investment accounts before applying ROC distributions (ITA
     * ss. 47(1), 53(2)(h)(i.1), 40(3)), so one account's low unpooled ACB does not trigger a spurious s. 40(3) capital
     * gain while the corporation's pooled ACB for that security is positive.
     */
    private void poolBeforeRoc() {
        var counts = new HashMap<String, Integer>();
        var rocSecurities = new HashSet<String>();
        for (int a = 0; a < investments.size(); a++) {
            var portfolio = investments.get(a).ledger.portfolio();
            if (!portfolio.holdsSecurities()) {
                continue;
            }
            var holdings = portfolio.investments();
            for (int i = 0; i < holdings.size(); i++) {
                var investment = holdings.get(i);
                var security = investment.findSecurity();
                if (security.isEmpty() || !portfolio.valueAt(i).isPositive()) {
                    continue;
                }
                counts.merge(security.get(), 1, Integer::sum);
                if (investment.getYields().getReturnOfCapitalRate().isPositive()) {
                    rocSecurities.add(security.get());
                }
            }
        }
        if (rocSecurities.stream().anyMatch(s -> counts.getOrDefault(s, 0) >= 2)) {
            Portfolio.averageIdentical(investmentPortfolios);
        }
    }

    /** A corporation is taxed on all of it. */
    private final class GrowthFlows implements AccountGrowth.Flows<CorporateFlow> {

        @Override
        public CorporateFlow earned(AccountId account, Distributions.Earning earning, LocalDate date) {
            return CorporateFlow.InvestmentIncome.builder()
                    .date(date)
                    .amount(earning.net())
                    .corporationId(id)
                    .accountId(account)
                    .gross(earning.gross())
                    .withheld(earning.withheld())
                    .character(earning.character())
                    .build();
        }

        @Override
        public CorporateFlow earnedUntaxed(AccountId account, Money amount, LocalDate date) {
            throw new IllegalStateException("A corporation's account " + account + " taxes its income");
        }

        @Override
        public CorporateFlow realized(AccountId account, Money gain, LocalDate date) {
            return CorporateFlow.RealizedGain.builder()
                    .date(date)
                    .amount(gain)
                    .corporationId(id)
                    .accountId(account)
                    .source(GainSource.RETURN_OF_CAPITAL)
                    .origin(GainSource.RETURN_OF_CAPITAL.origin())
                    .build();
        }

        @Override
        public List<CorporateFlow> paidOut(AccountId from, AccountId to, Money amount, LocalDate date) {
            return List.of(
                    CorporateFlow.Withdrawal.builder()
                            .date(date)
                            .amount(amount)
                            .corporationId(id)
                            .accountId(from)
                            .reason(CorporateFlow.Reason.PAID_OUT)
                            .origin(FlowOrigin.MANDATORY)
                            .build(),
                    CorporateFlow.Deposit.builder()
                            .date(date)
                            .amount(amount)
                            .corporationId(id)
                            .accountId(to)
                            .reason(CorporateFlow.Reason.PAID_OUT)
                            .origin(FlowOrigin.MANDATORY)
                            .build());
        }
    }

    /** A gain realized: a sale's takes the sale's own origin (what it was sold for), as the household's does. */
    private void realized(AccountId accountId, Money gain, GainSource source, LocalDate date, FlowOrigin origin) {
        if (!gain.isZero()) {
            booked.book(CorporateFlow.RealizedGain.builder()
                    .date(date)
                    .amount(gain)
                    .corporationId(id)
                    .accountId(accountId)
                    .source(source)
                    .origin(origin)
                    .build());
        }
    }

    private void move(CashSource from, CashSource to, Money amount, LocalDate date, FlowOrigin origin) {
        from.ledger.debit(amount);
        to.ledger.credit(amount);
        booked.book(CorporateFlow.Transfer.builder()
                .date(date)
                .amount(amount)
                .corporationId(id)
                .fromAccountId(from.id())
                .toAccountId(to.id())
                .origin(origin)
                .build());
    }

    private void credit(Source to, Money amount, LocalDate date) {
        if (amount.isPositive()) {
            var before = holdings(to);
            to.ledger.credit(amount);
            traded(to, before, date);
        }
    }

    private static Map<PropertyTrades.Held, PropertyTrades.Position> holdings(Source source) {
        return source.ledger
                .findPortfolio()
                .map(p -> PropertyTrades.positions(source.id(), p))
                .orElse(Map.of());
    }

    private void traded(Source source, Map<PropertyTrades.Held, PropertyTrades.Position> before, LocalDate date) {
        source.ledger.findPortfolio().ifPresent(p -> properties.traded(source.id(), p, before, date, true));
        valuedTrades = null;
    }

    /**
     * Matched against every owner's trades known so far (its own, the household's and the other corporations' latest),
     * net of the suspended ones realized this year: its own, and those a s. 88(1) subsidiary's winding-up passed to it.
     * s. 40(3.4)(a).
     */
    Money superficialLosses() {
        if (valuedOn != null) {
            return Money.sum(valuedTrades().denied().losses().values());
        }
        return Money.sum(
                trades.corporationDenied(id, taxYear, properties).losses().values());
    }

    /**
     * What other owners' superficial losses added to the cost base of what it bought (s. 53(1)(f)) went into its year's
     * sales' cost bases: each addition of the year the sales after its day take their share of, and what those of
     * earlier years left in what it held as the year opened, the year's sales (PropertyTrades.costMoved, as a reworked
     * year's are shared). Its statements' gains on them are more by it: its books have the cost it paid.
     */
    Money costAddedSold() {
        Money sold = Money.ZERO;
        for (var moved : costMovedEntries()) {
            for (var sales : moved.getValue().sales().values()) {
                sold = sold.plus(Money.sum(sales.values()));
            }
        }
        return sold;
    }

    /**
     * What of those additions, the year's and the earlier years' held, its year's sales left in what it holds at its
     * end, by holding: in the cost base the next year opens with, still not in its books.
     */
    Map<PropertyTrades.Held, Money> costAddedLeft() {
        var left = new LinkedHashMap<PropertyTrades.Held, Money>();
        for (var moved : costMovedEntries()) {
            if (moved.getValue().left().isPositive()) {
                left.merge(moved.getKey(), moved.getValue().left(), Money::plus);
            }
        }
        return left;
    }

    /** Each addition, the earlier years' held first, as the year's sales take it, by the holding it was added to. */
    private List<Map.Entry<PropertyTrades.Held, PropertyTrades.CostMoved>> costMovedEntries() {
        var moved = new ArrayList<Map.Entry<PropertyTrades.Held, PropertyTrades.CostMoved>>();
        costHeld.forEach(
                (held, amount) -> moved.add(Map.entry(held, properties.costMoved(held, beforeOpening, amount))));
        costAdded.forEach((day, added) ->
                added.forEach((held, amount) -> moved.add(Map.entry(held, properties.costMoved(held, day, amount)))));
        return moved;
    }

    /** What s. 112(3)(b) took off its losses on its year's sales for the dividends received on the shares. */
    Money lessDividendsReceived() {
        if (valuedOn != null) {
            return valuedTrades().denied().lessDividendsReceived();
        }
        return trades.corporationDenied(id, taxYear, properties).lessDividendsReceived();
    }

    /**
     * As earned, its trades' gains and losses as the capital property calculator gives them beside its Schedule 6, at
     * the cent (its losses suspended nil and those realized in the year among them, s. 40(3.4)), its distributions and
     * its closing subsidiaries' shares (not trades the calculator is asked of) as booked.
     */
    TaxableAmounts taxable() {
        var earnings = booked().earnings();
        Money gains = valuedOn != null
                ? valuedTrades().schedule6Gains()
                : trades.corporationSchedule6Gains(id, taxYear, properties);
        return earnings.earned()
                .plus(TaxCharacter.CAPITAL_GAIN, earnings.realized().negate())
                .plus(TaxCharacter.CAPITAL_GAIN, gains)
                .plus(TaxCharacter.CAPITAL_GAIN, booked().sharesGains());
    }

    /**
     * Each account's taxable dividends of the year as earned, its T5's boxes 24 and 10 (those paid before the plan's
     * start among them), in the accounts' order; an account that earned none, left out.
     */
    Map<AccountId, Dividends> dividendsByAccount() {
        var earnings = booked().earnings();
        var byAccount = new LinkedHashMap<AccountId, Dividends>();
        for (var account : accounts) {
            var earned = earnings.earned(account.id());
            var dividends = Dividends.builder()
                    .capital(Money.ZERO)
                    .eligible(earned.get(TaxCharacter.ELIGIBLE_DIVIDEND))
                    .nonEligible(earned.get(TaxCharacter.NON_ELIGIBLE_DIVIDEND))
                    .build();
            if (!dividends.taxable().isZero()) {
                byAccount.put(account.id(), dividends);
            }
        }
        return byAccount;
    }

    /**
     * Each account's T5 boxes 13 (interest) and 18 (capital gains dividends) of the year as earned (those paid before
     * the plan's start among them), in the accounts' order; an account that earned neither, left out.
     */
    List<CorporateT5Slip> t5Slips() {
        var earnings = booked().earnings();
        var slips = new ArrayList<CorporateT5Slip>();
        for (var account : accounts) {
            var earned = earnings.earned(account.id());
            Money interest = earned.get(TaxCharacter.INTEREST);
            Money capitalGainsDividends = earned.get(TaxCharacter.SLIP_CAPITAL_GAIN);
            if (interest.isPositive() || capitalGainsDividends.isPositive()) {
                slips.add(CorporateT5Slip.builder()
                        .payerId(PayerId.of(account.id().value()))
                        .interest(interest)
                        .capitalGainsDividends(capitalGainsDividends)
                        .build());
            }
        }
        return List.copyOf(slips);
    }

    /** T2 Schedule 6 line 890 as filed, at the cent: the tax is on the gains, the line their dollars. */
    Money capitalGainsOrLosses() {
        var taxable = taxable();
        return taxable.capitalGains();
    }

    /**
     * Capital gains and losses outside T5 box 18 (which goes on {@link #t5Slips()} and Schedule 6 line 875): trades,
     * dispositions of shares, and T3 box 21 trust capital gains.
     */
    Money capitalGainsOrLossesWithoutT5() {
        var taxable = taxable();
        return taxable.capitalGains().minus(taxable.get(TaxCharacter.SLIP_CAPITAL_GAIN));
    }

    /** Its Schedule 6 parts as filed (A, B, C and D; T5 box 18 capital gains dividends go on line 875). */
    T2Schedule6Parts schedule6() {
        return filedSchedule6().parts();
    }

    /** Its Schedule 6 parts without {@code windUpSharesGains} that the corporate tax calculator adds on wind-up. */
    T2Schedule6Parts schedule6Without(Money windUpSharesGains) {
        if (windUpSharesGains.isZero()) {
            return schedule6();
        }
        return filedSchedule6(booked().sharesGains().minus(windUpSharesGains), windUpSharesGains)
                .parts();
    }

    /**
     * Its Schedule 6 parts (A, B, C and D), each row in dollars: its trades' as the capital property calculator writes
     * them (A, C and D), its closing subsidiaries' shares in Part 1, real estate capital gains in Part 2 (line B), each
     * fund's trust capital gains distribution (T3 box 21) in Part 4 (the form's note to Part 4), and anything else
     * outside T5 box 18, a row of Part 4.
     */
    FiledSchedule6 filedSchedule6() {
        return filedSchedule6(booked().sharesGains(), Money.ZERO);
    }

    private FiledSchedule6 filedSchedule6(Money shares, Money excludedShares) {
        var earnings = booked().earnings();
        var capProp = valuedOn != null
                ? valuedTrades().schedule6()
                : trades.corporationSchedule6(id, taxYear, properties).orElse(null);
        var rows = new ArrayList<FiledSchedule6.Row>();
        addRow(rows, FiledSchedule6.Part.SHARES, shares);
        Money schedule6Gains = valuedOn != null
                ? valuedTrades().schedule6Gains()
                : trades.corporationSchedule6Gains(id, taxYear, properties);
        Money booked = schedule6Gains.plus(shares);
        for (var investment : investments) {
            Money distributed = earnings.income(investment.id()).get(TaxCharacter.TRUST_CAPITAL_GAIN);
            booked = booked.plus(distributed);
            addRow(rows, FiledSchedule6.Part.OTHER_PROPERTIES, distributed);
        }
        addRow(
                rows,
                FiledSchedule6.Part.OTHER_PROPERTIES,
                capitalGainsOrLossesWithoutT5().minus(excludedShares).minus(booked));
        addRow(rows, FiledSchedule6.Part.REAL_ESTATE, booked().realEstateCapitalGains());
        return FiledSchedule6.builder().capitalProperty(capProp).rows(rows).build();
    }

    private static void addRow(List<FiledSchedule6.Row> rows, FiledSchedule6.Part part, Money amount) {
        if (!amount.isZero()) {
            rows.add(FiledSchedule6.Row.builder().part(part).amount(amount).build());
        }
    }

    /** Each on its sale's day; a suspended one realized is taken off on the day it's realized. */
    SortedMap<LocalDate, Money> superficialLossesByDay() {
        if (valuedOn != null) {
            return valuedTrades().denied().byDay();
        }
        return trades.corporationDenied(id, taxYear, properties).byDay();
    }

    /** As {@link #superficialLossesByDay()} for a disposable CDA quote, skipping year-end state queries. */
    SortedMap<LocalDate, Money> superficialLossesByDayForQuote() {
        if (valuedOn != null) {
            return valuedTrades().denied().byDay();
        }
        return trades.corporationDeniedByDayForQuote(id, taxYear, properties);
    }

    PropertyTrades properties() {
        return properties;
    }

    boolean canReuseRealizedOn(LocalDate day) {
        return valuedOn == null && !trades.hasWindingUpOn(id, day);
    }

    int publishedVersion() {
        return trades.publishedVersion();
    }

    TradeRecord.QuoteRealized realizedByDayForQuote(LocalDate throughDay) {
        return trades.corporationRealizedByDayForQuote(id, taxYear, properties, throughDay);
    }

    SortedMap<LocalDate, Money> superficialLossesByDayWithRealized(SortedMap<LocalDate, Money> realizedByDay) {
        return trades.corporationDeniedByDayWithRealized(id, taxYear, properties, realizedByDay);
    }

    /** For the other owners' losses to be matched against (a later run replaces them). */
    void publish() {
        requireNonNull(publisher, "A copied run cannot publish trades to the shared trade record")
                .publishCorporation(id, taxYear, properties);
    }

    /** A corporation's add to no cost base (s. 40(3.4); s. 53(1)(f) follows only a superficial loss). */
    void fileDeniedLosses() {
        requireNonNull(publisher, "A copied run cannot file denied losses to the shared trade record")
                .corporationFiled(id, taxYear, properties);
    }

    /** s. 40(3.4)(b). */
    List<SuspendedLoss> suspendedLosses() {
        if (valuedOn != null) {
            return valuedTrades().suspendedAtEnd();
        }
        return trades.suspendedAtEnd(id, taxYear);
    }

    List<SuspendedLoss> passedOnLosses() {
        return trades.passedOn(id, taxYear);
    }

    @Override
    public FundingSource cashFlowAccount() {
        return cashFlowAccount;
    }

    @Override
    public List<? extends FundingSource> accounts() {
        return unmodifiableList(accounts);
    }

    @Override
    public void dynamicDebt(CorporateFlow.DynamicDebtEvent event) {
        debtBook.handleEvent(event, this, this::investmentBalance);
    }

    Money payExcluding(Money amount, FundingSourceId excludedId, LocalDate date, FlowOrigin origin) {
        return chain.payExcluding(amount, cashFlowAccount, excludedId, date, origin);
    }

    Money withdrawCashForMarginCall(Money amount, LocalDate date) {
        Money remaining = amount.atLeastZero();
        Money paid = Money.ZERO;
        for (var source : cash) {
            if (!remaining.isPositive()) {
                break;
            }
            Money take = source.drawable().min(remaining);
            if (take.isPositive()) {
                source.draw(take, date, FlowOrigin.STRATEGY);
                withdrew(payer, take, date, FlowOrigin.STRATEGY);
                paid = paid.plus(take);
                remaining = remaining.minus(take);
            }
        }
        return paid;
    }

    Money forceLiquidateForMarginCall(AccountId accountId, Money amount, LocalDate date) {
        for (var inv : investments) {
            if (inv.id().equals(accountId)) {
                Money take = amount.min(inv.ledger.portfolio().value().atLeastZero());
                if (!take.isPositive()) {
                    return Money.ZERO;
                }
                Money sold = inv.sell(take, date, FlowOrigin.STRATEGY);
                payer.ledger.debit(sold);
                withdrew(payer, sold, date, FlowOrigin.STRATEGY);
                return sold;
            }
        }
        return Money.ZERO;
    }

    private Money investmentBalance(AccountId accountId) {
        for (var inv : investments) {
            if (inv.id().equals(accountId)) {
                return inv.ledger.portfolio().value().atLeastZero();
            }
        }
        return Money.ZERO;
    }

    CorporateDebtBook debtBook() {
        return debtBook;
    }

    Map<DebtId, DebtYear> closedDebts() {
        return closedDebts;
    }

    Map<DebtId, Money> marginCalls() {
        return debtBook.marginCalls();
    }

    @Override
    public List<FundingSource> others() {
        return unmodifiableList(debtSources);
    }

    @Override
    public FundingSource source(FundingSourceId accountId) {
        var source = allSources.get(accountId);
        if (source == null) {
            throw new NoSuchElementException("No account or debt " + accountId + " of corporation " + id);
        }
        return source;
    }

    private Source account(FundingSourceId accountId) {
        var source = byId.get(accountId);
        if (source == null) {
            throw new NoSuchElementException("No account " + accountId + " of corporation " + id);
        }
        return source;
    }

    List<AccountLedger> cashLedgers() {
        return cash.stream().map(c -> c.ledger).toList();
    }

    List<AccountLedger> investmentLedgers() {
        return investments.stream().map(i -> i.ledger).toList();
    }

    List<AccountLedger> loanLedgers() {
        return unmodifiableList(loans);
    }

    CorporateBookedFlows booked() {
        return booked;
    }

    Money shortfall() {
        return chain.shortfall();
    }

    Money partIIIPaid() {
        return partIIIPaid;
    }

    Money partIIIShortfall() {
        return partIIIShortfall;
    }

    Money declaredPaid() {
        return declaredPaid;
    }

    Money investmentsLeft() {
        return investments.stream().map(InvestmentSource::drawable).collect(Money.summing());
    }

    List<CorporateYear.PaymentRoom> paymentRooms() {
        return List.copyOf(paymentRooms);
    }

    Money unpaidDividends() {
        return unpaidDividends;
    }

    /**
     * What a run holds back from what it pays, fixed for its round's key.
     *
     * @param declared    what its declared dividends may pay this year: a round found more would leave it unable to
     *     pay what it owes (its corporations statute's solvency test); none: no limit
     * @param inTrust     what it holds in trust as the year opens (ITA s. 227(4)), not its to pay with
     * @param forTheCrown closing before its run's last day, what it owes the Crown for the year and pays after it (its
     *     last tax still to settle, its payroll tax): held from a payment to a person after its closing day, a wage the
     *     liquidator pays in its winding-up, which the Crown's debts come before (the province's own statutes keep the
     *     Crown's priority; docs/model/corporations.md names them); zero otherwise
     * @param crownShare  what a dollar more paid (and deducted) to a person after its closing day frees of {@code
     *     forTheCrown}, so a round moves the payment most of the way to where its tax and it are both paid
     */
    @Builder(toBuilder = true)
    record Holds(
            @Nullable Money declared,
            Money inTrust,
            Money forTheCrown,
            Rate crownShare,
            @Nullable CorporationsStatute statute,
            @Nullable LocalDate closingDay,
            Money interCorporateClosingOwed) {

        Holds {
            requireNonNull(inTrust);
            requireNonNull(forTheCrown);
            requireNonNull(crownShare);
            interCorporateClosingOwed = interCorporateClosingOwed == null ? Money.ZERO : interCorporateClosingOwed;
        }
    }

    @RequiredArgsConstructor
    private abstract static sealed class Source implements FundingSource permits CashSource, InvestmentSource {
        final AccountLedger ledger;

        @Override
        public AccountId id() {
            return ledger.account().getId();
        }

        abstract Money drawable();

        abstract CashSource paying();

        @Override
        public Offer offer(LocalDate date) {
            Money drawable = drawable();
            return Offer.builder()
                    .maximum(drawable)
                    .fundable(Offer.fundableOf(drawable))
                    .build();
        }
    }

    private final class CashSource extends Source {
        final Money floor;

        CashSource(AccountLedger ledger, Money floor) {
            super(ledger);
            this.floor = floor;
        }

        @Override
        Money drawable() {
            return ledger.balance().atLeastZero().minus(floor).atLeastZero();
        }

        @Override
        CashSource paying() {
            return this;
        }

        @Override
        public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
            Money take = drawable().min(grossLimit.atLeastZero()).min(net).atLeastZero();
            draw(take, date, origin);
            return Taken.of(take, take);
        }

        @Override
        public Money spendReserve(Money amount, LocalDate date, FlowOrigin origin) {
            Money take = ledger.balance().atLeastZero().min(floor).min(amount);
            draw(take, date, origin);
            return take;
        }

        /** Drawn for another account's payment, it passes through that one as a transfer. */
        private void draw(Money amount, LocalDate date, FlowOrigin origin) {
            if (!amount.isPositive()) {
                return;
            }
            if (payer != this) {
                move(this, payer, amount, date, origin);
                if (!drawingAhead) {
                    payer.ledger.debit(amount);
                }
            } else {
                ledger.debit(amount);
            }
        }
    }

    private final class InvestmentSource extends Source {

        InvestmentSource(AccountLedger ledger) {
            super(ledger);
        }

        @Override
        Money drawable() {
            return debtBook.pledgedDrawableCap(id(), ledger.portfolio().value().atLeastZero());
        }

        @Override
        CashSource paying() {
            return cashFlowAccount;
        }

        @Override
        public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
            // A sale for whole cents (Portfolio's trades are), at least the net asked, within what can be sold.
            Money take = net.roundedTo(Money.CENT, RoundingMode.CEILING)
                    .min(drawable())
                    .min(grossLimit.atLeastZero().roundedTo(Money.CENT, RoundingMode.FLOOR))
                    .atLeastZero();
            Money sold = sell(take, date, origin);
            if (!drawingAhead) {
                payer.ledger.debit(sold);
            }
            return Taken.of(sold, sold);
        }

        Money sell(Money amount, LocalDate date, FlowOrigin origin) {
            if (!amount.isPositive()) {
                return Money.ZERO;
            }
            averageIdenticalBeforeSale(this);
            var before = holdings(this);
            Money gain = ledger.debit(amount);
            traded(this, before, date);
            booked.book(CorporateFlow.Withdrawal.builder()
                    .date(date)
                    .amount(amount)
                    .corporationId(id)
                    .accountId(id())
                    .reason(CorporateFlow.Reason.SALE)
                    .origin(origin)
                    .build());
            deposited(payer, amount, date, CorporateFlow.Reason.SALE, origin);
            realized(id(), gain, GainSource.SALE, date, origin);
            payer.ledger.credit(amount);
            return amount;
        }
    }

    private static final FundingContext NO_OWNER = _ -> {
        throw new UnsupportedOperationException("A corporation's accounts have no taxable owner");
    };
}
