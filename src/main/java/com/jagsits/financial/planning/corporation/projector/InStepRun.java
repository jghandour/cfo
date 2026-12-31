package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Supplier;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The corporations' taxation years run in step with the household's year (docs/architecture.md, The CDA in
 * step): each opened as the household's year starts or as its year before closes within it, advanced day by day
 * with the household's draws, quoted from, and closed on the household's first day after its last.
 */
final class InStepRun {
    private final List<Corporation> corporations;
    private final List<Corporation> order;
    private final Market market;
    private final LawChanges lawChanges;
    private final Timeline timeline;
    private final LifeEvents events;
    private final Map<CorporationId, CorporationState> states;
    private final RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache;
    private final LastRunPools elections;
    private final CorporatePayrolls payrolls;
    private final InterCorporateLoanBook loanBook;
    private final TrustPayoutsToCorporations trustPayouts;
    private final CorporateTaxRules rules;
    private final CorporateHst hst;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;
    private final DividendRoom room;
    private final TrustPayoutsByDate payoutsByDate;
    private final OpenYearValuation valuation;
    private final CohortClosing cohortClosing;
    private final CalendarYears calendarYears;

    /** What the household's year decided as it started ({@link #startHouseholdYear}); none while no year is. */
    private @Nullable StartedYear started;

    /** In step, the first last day of the open years (lastDayOfOpenYears); none while none is open. */
    private LocalDate nextLastDay = LocalDate.MAX;

    /** In step, the cohorts closed in the household's year so far, which its end assembles. */
    private final List<ClosedCohort> closedIn = new ArrayList<>();

    InStepRun(
            SimulationBooks books,
            TaxationYears taxationYears,
            OpenYears yearsOpen,
            DividendRoom room,
            TrustPayoutsByDate payoutsByDate,
            OpenYearValuation valuation,
            CohortClosing cohortClosing,
            CalendarYears calendarYears) {
        this.corporations = books.corporations();
        this.order = books.order();
        this.market = books.market();
        this.lawChanges = books.lawChanges();
        this.timeline = books.timeline();
        this.events = books.events();
        this.states = books.states();
        this.instalmentsCache = books.instalmentsCache();
        this.elections = books.elections();
        this.payrolls = books.payrolls();
        this.loanBook = books.loanBook();
        this.trustPayouts = books.trustPayouts();
        this.rules = books.rules();
        this.hst = books.hst();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
        this.room = room;
        this.payoutsByDate = payoutsByDate;
        this.valuation = valuation;
        this.cohortClosing = cohortClosing;
        this.calendarYears = calendarYears;
    }

    boolean isIdle() {
        return started == null && closedIn.isEmpty() && nextLastDay.equals(LocalDate.MAX);
    }

    void resetTransient() {
        started = null;
        closedIn.clear();
        nextLastDay = LocalDate.MAX;
    }

    void startHouseholdYear(Year y, List<CorporateFlow.Scheduled> known) {
        if (corporations.isEmpty() || y.isAfter(timeline.getLastYear())) {
            return;
        }
        var pool = new ArrayList<CorporateFlow.Scheduled>();
        taxationYears.corporationsIn(y).stream()
                .filter(DividendRoom::paysFromPools)
                .forEach(c -> pool.addAll(room.poolDividendsInCalendarYear(c, y).flows()));
        var flows = new ArrayList<>(known);
        flows.addAll(pool);
        var household = StartedYear.builder()
                .y(y)
                .pool(List.copyOf(pool))
                .paid(payrolls.year(y, flows))
                .build();
        loanBook.prepareYear(y, null);
        // A year open across the household's (a June 30 year opened July 1) stays open, the calendar year's payroll
        // and pool dividends dated in it given it; each corporation with none open opens the year holding the
        // household's first day in the plan.
        var firstDay = y.atDay(1).isBefore(timeline.startDate()) ? timeline.startDate() : y.atDay(1);
        for (var c : taxationYears.corporationsIn(y)) {
            var id = c.getId();
            var open = yearsOpen.find(id);
            var paid = household.paid().get(id);
            if (open != null) {
                if (paid != null) {
                    open.prepared().paid(paid);
                }
                if (!loanBook.isEmpty()) {
                    // Its loans' flows of this calendar year, known now, with last year's dated in it as committed.
                    open.loanFlows(loanBook.flowsFor(id, open.taxYear()));
                }
                open.addPaidUpToIt(receivedIn(household.pool(), id, open.taxYear()));
                continue;
            }
            var state = getRequired(states, id);
            var lastClosed = state.lastClosed();
            var taxYear = lastClosed != null
                            && !state.closes().isAfter(lastClosed.taxYear().end())
                    ? TaxationYears.nextAfterClosing(c, lastClosed.taxYear())
                    : taxationYears.filedTaxYear(id, c.taxYearContaining(firstDay));
            openInStep(
                    c,
                    taxYear,
                    Year.from(taxYear.end()),
                    TaxationYears.datedIn(taxYear, flows),
                    household.pool(),
                    TaxationYears.payrollsOf(paid));
        }
        started = household;
        nextLastDay = yearsOpen.lastDayOfOpenYears();
    }

    /**
     * Opens a corporation's taxation year in step with the household: prepared and, where it isn't its last, its
     * first round begun so it goes day by day, and the run its quotes are read from.
     *
     * @param yearEnd the calendar year it ends in, which the last run's figures and the associates are keyed by
     * @param flows the flows known as it opens, dated in its year
     * @param pool the household year's class dividends out of pools
     * @param payrolls the payrolls of the calendar years its days touch, as far as decided
     */
    private void openInStep(
            Corporation c,
            TaxYear taxYear,
            Year yearEnd,
            List<CorporateFlow.Scheduled> flows,
            List<CorporateFlow.Scheduled> pool,
            Map<Year, CorporatePayrolls.Paid> payrolls) {
        var state = getRequired(states, c.getId());
        var prepared = state.prepare(CorporationState.PrepareInputs.builder()
                .taxYear(taxYear)
                .timeline(timeline)
                .market(market)
                .corporateHst(hst)
                .hstAssociates(threshold -> taxationYears.associatesInThreshold(c, threshold))
                .paid(payrolls)
                .instalmentsCache(instalmentsCache)
                .build());
        var year = new OpenYear(taxYear, prepared);
        yearsOpen.open(c.getId(), year);
        var inputs = prepared.inputs(flows);
        // Day by day only a year that isn't its last.
        if (!inputs.closing()) {
            var key = OpenCorporateYear.firstKey(
                    prepared.taxPayments(inputs),
                    loanBook.flowsFor(c.getId(), taxYear),
                    loanBook.closingOwedByBorrower(c.getId()));
            var run = OpenCorporateYear.begin(state, inputs, c.getId(), key);
            // A day's CDA is quoted with the tax payments the year's return requires as far as they're known as it
            // starts: this run's opening (last year's tax and balance), the year's own dividend refund and tax as
            // the last run's return found them (s. 157(2.1), (3)(b)); its payers' pool dividends paid up to it.
            // Before a run has worked the year, the first round's.
            var received = receivedIn(pool, c.getId(), taxYear);
            var lastRun = elections.tax(c.getId(), yearEnd);
            var quoteKey = key.toBuilder()
                    .taxPayments(lastRun == null ? key.taxPayments() : prepared.taxPayments(inputs, lastRun))
                    .paidUpToIt(received)
                    .build();
            elections.quotable(c.getId(), yearEnd);
            year.begin(
                    key,
                    run,
                    quoteKey,
                    quoteKey.equals(key) ? run : OpenCorporateYear.begin(state, inputs, c.getId(), quoteKey),
                    lastRun != null);
        }
    }

    LocalDate nextLastDay() {
        return nextLastDay;
    }

    Map<CorporationId, TaxYear> closeBefore(
            LocalDate day,
            List<CorporateFlow.Scheduled> before,
            Set<CorporationId> unknown,
            LoansNotRepaid loansNotRepaid) {
        var household = started;
        if (household == null || !nextLastDay.isBefore(day)) {
            return Map.of();
        }
        var closed = new LinkedHashMap<CorporationId, TaxYear>();
        closeThrough(household, day.minusDays(1), before, unknown, loansNotRepaid, closed);
        return closed;
    }

    /**
     * Closes, in the order of their last days, each cohort of the years open in step whose last day is on or before
     * {@code through}: the open years not closing run first through the day after it (so a counterparty's run is
     * on its day), the cohort's rounds go on from its members' advanced runs (closeCohort), and each member's next
     * year opens at once where it begins in the household's year, else as the next household year starts.
     *
     * @param before the household year's flows as known through the day (its pool dividends not among them); each
     *     member takes those dated in its year, with those carried to it
     * @param unknown the corporations whose draws of the household's year aren't typed by day, the other open years
     *     advanced without them (the household's segments of the members closing frozen, none of them among it)
     * @param closed each corporation's year closed, added to
     */
    private void closeThrough(
            StartedYear household,
            LocalDate through,
            List<CorporateFlow.Scheduled> before,
            Set<CorporationId> unknown,
            LoansNotRepaid loansNotRepaid,
            Map<CorporationId, TaxYear> closed) {
        var y = household.y();
        var lastDay = Years.lastDay(y);
        var flows = new ArrayList<>(before);
        flows.addAll(household.pool());
        while (!nextLastDay.isAfter(through)) {
            var e = nextLastDay;
            // The years ending on the day, and each closing in its open year by then (the earliest cohort ending
            // on or after its day), in the plan's order.
            var cohort = new ArrayList<Corporation>();
            var years = new LinkedHashMap<CorporationId, TaxYear>();
            for (var c : corporations) {
                var year = yearsOpen.find(c.getId());
                if (year == null) {
                    continue;
                }
                var taxYear = year.taxYear();
                var last =
                        events.findClosing(c.getId()).filter(taxYear::contains).orElse(taxYear.end());
                if (!last.isAfter(e)) {
                    cohort.add(c);
                    years.put(c.getId(), taxYear);
                }
            }
            var selected = cohortClosing.splitSecondInYear(cohort, y);
            if (e.isBefore(lastDay)) {
                // The household's segments of the members' years closing were frozen first (LockstepFunding), their
                // flows among before's: none is among unknown.
                advance(e.plusDays(1), before, unknown);
            }
            var order = this.order.stream().filter(selected::contains).toList();
            closedIn.add(cohortClosing.closeCohort(CohortClosing.CohortInputs.builder()
                    .year(y)
                    .cohort(selected)
                    .payersFirst(order)
                    .flows(flows)
                    .paid(id -> Map.of())
                    .opened(true)
                    .loansNotRepaid(loansNotRepaid)
                    .build()));
            for (var c : selected) {
                var taxYear = getRequired(years, c.getId());
                closed.put(c.getId(), taxYear);
                var state = getRequired(states, c.getId());
                if (!state.closes().isAfter(taxYear.end())) {
                    continue;
                }
                var regularNext = c.taxYearAfter(taxYear);
                if (regularNext.start().isAfter(lastDay)) {
                    continue;
                }
                var next = taxationYears.filedTaxYear(c.getId(), regularNext);
                openInStep(
                        c,
                        next,
                        Year.from(next.end()),
                        TaxationYears.datedIn(next, flows),
                        household.pool(),
                        TaxationYears.payrollsOf(household.paid().get(c.getId())));
            }
            nextLastDay = yearsOpen.lastDayOfOpenYears();
        }
    }

    void advance(LocalDate day, List<CorporateFlow.Scheduled> before, Set<CorporationId> unknown) {
        var household = started;
        if (household == null) {
            return;
        }
        // Each corporation's open year holding the day: those whose draws aren't known by it dropped first, then
        // the first rounds, then the runs quotes are read from, each checked against its first round.
        for (var entry : yearsOpen.entries()) {
            if (entry.getValue().taxYear().contains(day) && unknown.contains(entry.getKey())) {
                entry.getValue().dropRuns();
            }
        }
        var flows = new ArrayList<>(before);
        flows.addAll(household.pool());
        for (var entry : yearsOpen.entries()) {
            var id = entry.getKey();
            var year = entry.getValue();
            var run = year.advanced();
            if (run == null || !year.taxYear().contains(day)) {
                continue;
            }
            var inputs = year.prepared().inputs(OpenYears.flowsIn(year, flows));
            if (!run.replan(OpenCorporateYear.flows(inputs, id, requireNonNull(year.key())))) {
                year.dropAdvanced();
                continue;
            }
            run.advanceTo(day);
        }
        for (var entry : yearsOpen.entries()) {
            var id = entry.getKey();
            var year = entry.getValue();
            var run = year.quoteBase();
            if (run == null || run == year.advanced() || !year.taxYear().contains(day)) {
                continue;
            }
            if (year.advanced() == null) {
                year.dropQuoteBase();
                continue;
            }
            var inputs = year.prepared().inputs(OpenYears.flowsIn(year, flows));
            if (!run.replan(OpenCorporateYear.flows(inputs, id, requireNonNull(year.quoteKey())))) {
                year.dropQuoteBase();
                continue;
            }
            run.advanceTo(day);
        }
    }

    @Nullable
    Money cdaBelowOpening(
            CorporationId corporationId, LocalDate day, List<CorporateFlow.Scheduled> before, Money paid) {
        var year = openHolding(corporationId, day);
        if (year == null || year.advanced() == null) {
            unquoted(corporationId, day);
            return null;
        }
        var pool = requireNonNull(started).pool();
        var prepared = year.prepared();
        var key = requireNonNull(year.quoteKey());
        var dayRun = dayRun(
                year,
                corporationId,
                day,
                () -> {
                    var given = new ArrayList<CorporateFlow.Scheduled>(before.size() + pool.size());
                    given.addAll(before);
                    given.addAll(pool);
                    return prepared.inputs(OpenYears.flowsIn(year, given));
                },
                key);
        var state = getRequired(states, corporationId);
        elections.quoted(corporationId, day, key.taxPayments(), year.quotedWithLastRunsKey());
        if (dayRun != null && dayRun.canAddOnDay(day)) {
            var zeroBelow = year.dayZeroCdaBelow();
            var zeroSurplus = year.dayZeroCashSurplus();
            if (!paid.isPositive()) {
                if (zeroBelow != null) {
                    return zeroBelow;
                }
                var zeroRun = dayRun.copyForQuote();
                zeroRun.advanceTo(day.plusDays(1));
                var received = receivedUpTo(key.paidUpToIt(), day);
                var later = elections.foundLater(corporationId, year.taxYear());
                var realized = cachedRealized(year, zeroRun, day);
                Money zeroBalance = OpenCorporateYear.cdaBeforeDividendsOn(
                        zeroRun,
                        OpenCorporateYear.CdaQuery.builder()
                                .state(state)
                                .day(day)
                                .received(received)
                                .later(later)
                                .rules(rules)
                                .law(lawChanges)
                                .cachedRealizedByDay(realized)
                                .build());
                zeroBelow = state.balances().notional().cda().atLeastZero().minus(zeroBalance.atLeastZero());
                zeroSurplus = dayRun.hasSimpleDayForCda(day) ? zeroRun.cashFlowSurplus() : null;
                year.dayZeroQuote(zeroBelow, zeroSurplus);
                return zeroBelow;
            }
            if (zeroBelow != null && zeroSurplus != null && !paid.isGreaterThan(zeroSurplus)) {
                return zeroBelow;
            }
            if (zeroBelow == null && dayRun.hasSimpleDayForCda(day) && !paid.isGreaterThan(dayRun.cashFlowSurplus())) {
                var zeroRun = dayRun.copyForQuote();
                zeroRun.advanceTo(day.plusDays(1));
                var received = receivedUpTo(key.paidUpToIt(), day);
                var later = elections.foundLater(corporationId, year.taxYear());
                var realized = cachedRealized(year, zeroRun, day);
                Money zeroBalance = OpenCorporateYear.cdaBeforeDividendsOn(
                        zeroRun,
                        OpenCorporateYear.CdaQuery.builder()
                                .state(state)
                                .day(day)
                                .received(received)
                                .later(later)
                                .rules(rules)
                                .law(lawChanges)
                                .cachedRealizedByDay(realized)
                                .build());
                zeroBelow = state.balances().notional().cda().atLeastZero().minus(zeroBalance.atLeastZero());
                zeroSurplus = zeroRun.cashFlowSurplus();
                year.dayZeroQuote(zeroBelow, zeroSurplus);
                if (!paid.isGreaterThan(zeroSurplus)) {
                    return zeroBelow;
                }
            }
            var run = dayRun.copyForQuote();
            run.addFlowOnDay(
                    day,
                    CorporateFlow.Dividend.builder()
                            .date(day)
                            .amount(paid)
                            .corporationId(corporationId)
                            .type(DividendType.NON_ELIGIBLE)
                            .origin(FlowOrigin.STRATEGY)
                            .build());
            run.advanceTo(day.plusDays(1));
            var received = receivedUpTo(key.paidUpToIt(), day);
            var later = elections.foundLater(corporationId, year.taxYear());
            var realized = cachedRealized(year, run, day);
            Money balance = OpenCorporateYear.cdaBeforeDividendsOn(
                    run,
                    OpenCorporateYear.CdaQuery.builder()
                            .state(state)
                            .day(day)
                            .received(received)
                            .later(later)
                            .rules(rules)
                            .law(lawChanges)
                            .cachedRealizedByDay(realized)
                            .build());
            return state.balances().notional().cda().atLeastZero().minus(balance.atLeastZero());
        }
        var given = new ArrayList<CorporateFlow.Scheduled>(before.size() + pool.size());
        given.addAll(before);
        given.addAll(pool);
        var flows = OpenYears.flowsIn(year, given);
        if (paid.isPositive()) {
            // The day's dividends as the cash they take: the CDA before them doesn't count their types.
            flows.add(CorporateFlow.Dividend.builder()
                    .date(day)
                    .amount(paid)
                    .corporationId(corporationId)
                    .type(DividendType.NON_ELIGIBLE)
                    .origin(FlowOrigin.STRATEGY)
                    .build());
        }
        var inputs = prepared.inputs(flows);
        var received = receivedUpTo(key.paidUpToIt(), day);
        var later = elections.foundLater(corporationId, year.taxYear());
        Money balance;
        var run = dayRun == null ? null : dayRun.copyForQuote();
        if (run != null && run.replan(OpenCorporateYear.flows(inputs, corporationId, key))) {
            run.advanceTo(day.plusDays(1));
            var realized = cachedRealized(year, run, day);
            balance = OpenCorporateYear.cdaBeforeDividendsOn(
                    run,
                    OpenCorporateYear.CdaQuery.builder()
                            .state(state)
                            .day(day)
                            .received(received)
                            .later(later)
                            .rules(rules)
                            .law(lawChanges)
                            .cachedRealizedByDay(realized)
                            .build());
        } else {
            balance = OpenCorporateYear.cdaBeforeDividends(
                    inputs,
                    key,
                    OpenCorporateYear.CdaQuery.builder()
                            .state(state)
                            .day(day)
                            .received(received)
                            .later(later)
                            .rules(rules)
                            .law(lawChanges)
                            .build());
        }
        return state.balances().notional().cda().atLeastZero().minus(balance.atLeastZero());
    }

    /**
     * Realized suspended-loss adjustments on or before {@code day} for a disposable CDA quote. Reuses the day's cached
     * adjustments when the trial run's trades are identical to the cached base, or when there are no prior suspended
     * losses (a brand-new loss suspended on {@code day} cannot realize on {@code day} under s. 40(3.4)(b)(i), and
     * {@code day} is not a winding-up day); otherwise recomputes with the trial run's trades.
     */
    private static @Nullable SortedMap<LocalDate, Money> cachedRealized(
            OpenYear year, CorporateYearRun run, LocalDate day) {
        if (!run.canReuseRealizedOn(day)) {
            return null;
        }
        var cached = year.dayRealized();
        var base = year.dayRealizedBase();
        if (cached != null && base != null) {
            if (!cached.hasPending()
                    || run.properties().sameTrades(base)
                    || (cached.safeFloorsValid()
                            && (cached.safeFloorsRequireSameBought()
                                    ? run.properties().sameNonSaleTradesForQuote(base)
                                    : run.properties().sameMetadataForQuote(base))
                            && run.properties().holdsAtLeast(cached.safeFloors(), day))) {
                return cached.byDay();
            }
            return run.realizedByDayForQuote(day).byDay();
        }
        var yearCached = year.yearRealized();
        var yearBase = year.yearRealizedBase();
        var yearDay = year.yearRealizedDay();
        if (yearCached != null
                && yearBase != null
                && yearDay != null
                && !day.isBefore(yearDay)
                && yearCached.yearSafeValid()
                && run.publishedVersion() == year.yearRealizedPublishedVersion()
                && run.properties().sameMetadataForQuote(yearBase)
                && run.properties().sameLossesBefore(day, yearBase, yearDay)
                && run.properties()
                        .holdsAtLeastBetween(
                                yearCached.safeFloors(), year.taxYear().start(), day)) {
            year.dayRealized(yearCached, run.properties());
            return yearCached.byDay();
        }
        var computed = run.realizedByDayForQuote(day);
        year.dayRealized(computed, run.properties());
        if (computed.yearSafeValid()) {
            year.yearRealized(computed, run.properties(), day, run.publishedVersion());
        }
        return computed.byDay();
    }

    private static List<CorporateFlow> receivedUpTo(List<CorporateFlow> paidUpToIt, LocalDate day) {
        if (paidUpToIt.isEmpty()) {
            return List.of();
        }
        var received = new ArrayList<CorporateFlow>(paidUpToIt.size());
        for (int i = 0; i < paidUpToIt.size(); i++) {
            var f = paidUpToIt.get(i);
            if (!f.date().isAfter(day)) {
                received.add(f);
            }
        }
        return received;
    }

    void unquoted(CorporationId corporationId, LocalDate day) {
        var year = openHolding(corporationId, day);
        var taxYear = year != null ? year.taxYear() : taxationYears.taxYearOf(corporationId, day);
        elections.unquoted(corporationId, Year.from(taxYear.end()));
    }

    /**
     * The corporation's open year holding {@code day}; none while no household year is started. A day before it, in
     * a year it closed, throws: a closed year takes nothing more.
     */
    private @Nullable OpenYear openHolding(CorporationId corporationId, LocalDate day) {
        if (started == null) {
            return null;
        }
        var year = yearsOpen.find(corporationId);
        if (year != null && day.isBefore(year.taxYear().start())) {
            throw new IllegalStateException(
                    corporationId + "'s taxation year holding " + day + " is closed: it takes nothing more");
        }
        return year != null && year.taxYear().contains(day) ? year : null;
    }

    @Nullable
    Money netAssetsOn(CorporationId corporationId, LocalDate day, List<CorporateFlow.Scheduled> before) {
        var year = openHolding(corporationId, day);
        if (year == null) {
            return null;
        }
        var y = Year.from(year.taxYear().end());
        var given = new ArrayList<>(before);
        given.addAll(requireNonNull(started).pool());
        var flows = OpenYears.flowsIn(year, given);
        var state = getRequired(states, corporationId);
        var prepared = year.prepared();
        var inputs = prepared.inputs(flows);
        // The first key worked out whether the year has one or not, as the run's calls and allocation have it.
        var first = OpenCorporateYear.firstKey(
                prepared.taxPayments(inputs),
                loanBook.flowsFor(corporationId, year.taxYear()),
                loanBook.closingOwedByBorrower(corporationId));
        var own = year.key();
        var key = own != null ? own : first;
        CorporateYearRun run = null;
        var advanced = year.advanced();
        if (advanced != null) {
            var copy = advanced.copy();
            if (copy.replan(OpenCorporateYear.flows(inputs, corporationId, key))) {
                run = copy;
            }
        }
        if (run == null) {
            run = OpenCorporateYear.begin(state, inputs, corporationId, key);
        }
        run.advanceTo(day.plusDays(1));
        run.growTo(day);
        var opening = state.balances();
        var interCorporate = loanBook.balanceSheetValuesOn(
                corporationId, y, day, year.taxYear(), run.booked().flows());
        Money assets = run.cashLeft()
                .plus(run.investmentsLeft())
                .plus(state.realPropertyValueOn(day))
                .plus(state.owedAtYearEnd(run.booked()))
                .plus(interCorporate.receivableTotal());
        Money taxBalancePaid = run.booked().flows().stream()
                .filter(CorporateFlow.TaxBalance.class::isInstance)
                .map(CorporateFlow::amount)
                .collect(Money.summing());
        Money unpaidTaxOwing = opening.opening().lastYearBalance().minus(taxBalancePaid);
        Money liabilities = unpaidTaxOwing
                .plus(Money.sum(
                        opening.taxInstalmentsDue().tailMap(day.plusDays(1)).values()))
                .plus(Money.sum(
                        opening.remittancesDue().tailMap(day.plusDays(1)).values()))
                .plus(opening.payrollTaxOwing())
                .plus(run.booked().salariesOwing())
                .plus(state.loansAtYearEnd(run.booked()))
                .plus(interCorporate.payableTotal())
                .plus(state.staticBankDebtOn(day))
                .plus(run.debtBook().totalBalance());
        return assets.minus(liabilities);
    }

    /**
     * The corporation's quoting run applied through the days before {@code day}, kept for the day's quotes: a copy
     * of the one advanced to the month's start, the days since applied; none where the flows before the day aren't
     * those it applied.
     */
    private static @Nullable CorporateYearRun dayRun(
            OpenYear year,
            CorporationId corporationId,
            LocalDate day,
            Supplier<CorporateYearInputs> inputs,
            OpenCorporateYear.RunKey key) {
        if (year.dayRunIsOn(day)) {
            return year.dayRun();
        }
        var base = year.quoteBase();
        CorporateYearRun run = null;
        if (base != null) {
            run = base.copyForQuote();
            if (run.replan(OpenCorporateYear.flows(inputs.get(), corporationId, key))) {
                run.advanceTo(day);
            } else {
                run = null;
            }
        }
        year.dayRun(day, run);
        return run;
    }

    /** What its payers pay it in its taxation year, among the calendar year's pool dividends. */
    private static List<CorporateFlow> receivedIn(
            List<CorporateFlow.Scheduled> pool, CorporationId corporationId, TaxYear taxYear) {
        return pool.stream()
                .filter(f -> taxYear.contains(f.date())
                        && f.findRecipient().filter(corporationId::equals).isPresent())
                .map(CorporateFlow.class::cast)
                .toList();
    }

    /**
     * What the household's year decided for every corporation as it started: the class dividends out of pools and
     * the payrolls, read by each corporation's open year.
     */
    @Builder(toBuilder = true)
    private record StartedYear(
            Year y, List<CorporateFlow.Scheduled> pool, Map<CorporationId, CorporatePayrolls.Paid> paid) {
        StartedYear {
            pool = List.copyOf(pool);
            paid = Maps.copyOf(paid);
        }
    }

    /**
     * The household's year ended: the year in step where the household started it ({@link #startHouseholdYear}), none
     * where it didn't; what it started is forgotten either way.
     *
     * @param scheduled the household year's flows, without its pool dividends
     */
    Optional<CorporationsYear> yearEnded(
            Year y, List<CorporateFlow.Scheduled> scheduled, LoansNotRepaid loansNotRepaid) {
        var household = started != null && started.y().equals(y) ? started : null;
        started = null;
        if (household == null) {
            return Optional.empty();
        }
        var flows = new ArrayList<>(scheduled);
        flows.addAll(household.pool());
        return Optional.of(yearEndedInStep(y, household, scheduled, flows, loansNotRepaid));
    }

    /**
     * The household's year ended in step, a year ending on another day than December 31: each cohort still open
     * whose last day is in it closed in the order of their last days (closeThrough), with those closed within it
     * assembled; a year open past its end keeps the year's flows dated in it for its close.
     *
     * @param scheduled the household year's flows, without its pool dividends
     * @param flows the same with them
     */
    private CorporationsYear yearEndedInStep(
            Year y,
            StartedYear household,
            List<CorporateFlow.Scheduled> scheduled,
            List<CorporateFlow.Scheduled> flows,
            LoansNotRepaid loansNotRepaid) {
        closeThrough(household, Years.lastDay(y), scheduled, Set.of(), loansNotRepaid, new LinkedHashMap<>());
        if (y.equals(timeline.getLastYear()) && !loanBook.isEmpty()) {
            yearsOpen.reconcileOpenLoansAtPlanEnd(y, flows);
        }
        // Each year still open is valued as it stands today, before one an estate winds up the day after is
        // dropped.
        var valued = new LinkedHashMap<CorporationId, CorporationsYear.Valued>();
        var notValued = new LinkedHashMap<CorporationId, String>();
        valuation.valueOpenYears(y, flows, valued, notValued);
        // Those the year doesn't hold (wound up before it) are dropped with them, as every year ending December 31
        // is.
        yearsOpen.keepOnly(taxationYears.corporationsIn(y.plusYears(1)).stream()
                .map(Corporation::getId)
                .toList());
        yearsOpen.all().forEach(year -> year.carry(flows));
        if (trustPayouts.paysAny() && !yearsOpen.isEmpty()) {
            var payouts = payoutsByDate.trustPayoutsCarried(y, flows);
            yearsOpen.all().forEach(year -> year.carry(payouts));
        }
        nextLastDay = yearsOpen.lastDayOfOpenYears();
        var closed = List.copyOf(closedIn);
        closedIn.clear();
        return calendarYears.assemble(y, closed, valued, notValued);
    }
}
