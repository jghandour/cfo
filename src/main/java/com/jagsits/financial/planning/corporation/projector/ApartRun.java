package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import org.jspecify.annotations.Nullable;

/**
 * The corporations' taxation years run apart from the household: a calendar year's cohorts closed in the order
 * of their last days, each member's next year opened at once; and past the plan's end, on to the day an estate
 * winds them up.
 */
final class ApartRun {
    private final List<Corporation> corporations;
    private final List<Corporation> order;
    private final Market market;
    private final Timeline timeline;
    private final LifeEvents events;
    private final Map<CorporationId, CorporationState> states;
    private final RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache;
    private final InterCorporateLoanBook loanBook;
    private final CorporateHst hst;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;
    private final DividendRoom room;
    private final OpenYearValuation valuation;
    private final CohortClosing cohortClosing;
    private final CalendarYears calendarYears;

    /**
     * Apart: the flows calendar years already ended gave that are dated in a year still open (a June 30 year's
     * July to December), which its close takes with its own calendar year's.
     */
    private List<CorporateFlow.Scheduled> carried = List.of();

    /** The wind-up day the run went on to past the plan's end, and its years; none yet. */
    private @Nullable LocalDate ranTo;

    private final List<CorporationsYear> ranToYears = new ArrayList<>();

    ApartRun(
            SimulationBooks books,
            TaxationYears taxationYears,
            OpenYears yearsOpen,
            DividendRoom room,
            OpenYearValuation valuation,
            CohortClosing cohortClosing,
            CalendarYears calendarYears) {
        this.corporations = books.corporations();
        this.order = books.order();
        this.market = books.market();
        this.timeline = books.timeline();
        this.events = books.events();
        this.states = books.states();
        this.instalmentsCache = books.instalmentsCache();
        this.loanBook = books.loanBook();
        this.hst = books.hst();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
        this.room = room;
        this.valuation = valuation;
        this.cohortClosing = cohortClosing;
        this.calendarYears = calendarYears;
    }

    /** The years run past the plan's end so far ({@link #runTo}), oldest first. */
    List<CorporationsYear> ranToYears() {
        return Collections.unmodifiableList(ranToYears);
    }

    boolean isIdle() {
        return ranTo == null && ranToYears.isEmpty() && carried.isEmpty();
    }

    void resetTransient() {
        carried = List.of();
        ranTo = null;
        ranToYears.clear();
    }

    /**
     * The calendar year's taxation years run apart from the household: each cohort ending in it closed in the
     * order of their last days (closeCohort), each member's next year opened at once, the flows given dated in a
     * year still open carried to its close. Every year ending December 31, the year's corporations are one cohort
     * and nothing is carried: the calls of a year that is one cohort, in the same order.
     *
     * @param flows the calendar year's flows, its pool dividends among them
     * @param paid each corporation's payroll for the calendar year
     */
    CorporationsYear apart(
            Year y,
            List<Corporation> corporations,
            List<Corporation> payersFirst,
            List<CorporateFlow.Scheduled> flows,
            Map<CorporationId, CorporatePayrolls.Paid> paid,
            LoansNotRepaid loansNotRepaid) {
        paid.forEach((id, p) -> {
            yearsOpen.paid(id, y, p);
            // A year prepared as the calendar year before ended (keptOpenApart) learns this year's payroll now.
            var kept = yearsOpen.find(id);
            if (kept != null) {
                kept.prepared().paid(p);
            }
        });
        var all = new ArrayList<>(carried);
        all.addAll(flows);
        seedApartYears(y, corporations);
        for (var c : corporations) {
            if (DividendRoom.paysFromPools(c)) {
                all.addAll(room.poolDividendsInYear(c, yearsOpen.apartYear(c.getId()), y)
                        .flows());
            }
        }
        var closed = new ArrayList<ClosedCohort>();
        var lastDayOfY = Years.lastDay(y);
        var active = new ArrayList<>(corporations);
        while (true) {
            var remaining = cohorts(y, active);
            if (remaining.isEmpty()) {
                break;
            }
            var cohort = cohortClosing.splitSecondInYear(remaining.getFirst(), y);
            var order = payersFirst.stream().filter(cohort::contains).toList();
            closed.add(cohortClosing.closeCohort(CohortClosing.CohortInputs.builder()
                    .year(y)
                    .cohort(cohort)
                    .payersFirst(order)
                    .flows(all)
                    .paid(id -> yearsOpen.payrollsIn(id, yearsOpen.apartYear(id)))
                    .opened(false)
                    .loansNotRepaid(loansNotRepaid)
                    .build()));
            // Each member's next year opens the day after its last: one closing in the same calendar year opens
            // its short closing taxation year in y (a second taxation year ending in y, s. 125(5)(a), (b)); a
            // member that just closed has no next year. Pool dividends of the next year dated in this calendar
            // year are sized now from the real close.
            for (var c : cohort) {
                var state = getRequired(states, c.getId());
                var closedYear = yearsOpen.apartYear(c.getId());
                if (!state.closes().isAfter(closedYear.end())) {
                    active.remove(c);
                    yearsOpen.openApart(c.getId(), TaxationYears.nextAfterClosing(c, closedYear));
                    continue;
                }
                var regularNext = c.taxYearAfter(closedYear);
                var next = taxationYears.filedTaxYear(c.getId(), regularNext);
                yearsOpen.openApart(c.getId(), next);
                if (DividendRoom.paysFromPools(c) && !next.start().isAfter(lastDayOfY)) {
                    all.addAll(room.poolDividendsInYear(c, next, y).flows());
                }
            }
        }
        LocalDate firstOpen = null;
        for (var c : corporations) {
            var openYear = yearsOpen.findApartYear(c.getId());
            if (openYear == null) {
                continue;
            }
            var start = openYear.start();
            yearsOpen.forgetPayrollsBefore(c.getId(), Year.from(start));
            firstOpen = firstOpen == null || start.isBefore(firstOpen) ? start : firstOpen;
        }
        LocalDate from = firstOpen;
        carried = from == null || Year.from(from).isAfter(y)
                ? List.of()
                : all.stream().filter(f -> !f.date().isBefore(from)).toList();
        // Each year open at the calendar year's December 31 is prepared now, valued as it stands that day, and kept
        // to its close (closeCohort), as a year open in step is; one an estate winds up the day after is valued,
        // then dropped.
        var lastDay = Years.lastDay(y);
        for (var c : corporations) {
            var id = c.getId();
            var next = yearsOpen.findApartYear(id);
            if (next == null) {
                yearsOpen.take(id);
                continue;
            }
            var kept = yearsOpen.find(id);
            if (kept != null && !kept.taxYear().equals(next)) {
                yearsOpen.take(id);
                kept = null;
            }
            if (kept == null
                    && next.contains(lastDay)
                    && !next.end().equals(lastDay)
                    && !getRequired(states, id).closes().isBefore(next.start())) {
                // One begun already in the calendar year, for a holder closing earlier to read what it paid
                // (runThrough), is the year as prepared: kept, not prepared again.
                var begun = yearsOpen.takeBegun(id);
                if (begun != null && begun.taxYear().equals(next)) {
                    yearsOpen.open(id, begun);
                } else {
                    var prepared = getRequired(states, id)
                            .prepare(CorporationState.PrepareInputs.builder()
                                    .taxYear(next)
                                    .timeline(timeline)
                                    .market(market)
                                    .corporateHst(hst)
                                    .hstAssociates(threshold -> taxationYears.associatesInThreshold(c, threshold))
                                    .paid(yearsOpen.payrollsIn(id, next))
                                    .instalmentsCache(instalmentsCache)
                                    .build());
                    yearsOpen.open(id, new OpenYear(next, prepared));
                }
            }
        }
        if (y.equals(timeline.getLastYear()) && !loanBook.isEmpty()) {
            yearsOpen.reconcileOpenLoansAtPlanEnd(y, all);
        }
        var valued = new LinkedHashMap<CorporationId, CorporationsYear.Valued>();
        var notValued = new LinkedHashMap<CorporationId, String>();
        valuation.valueOpenYears(y, all, valued, notValued);
        yearsOpen.keepOnly(taxationYears.corporationsIn(y.plusYears(1)).stream()
                .map(Corporation::getId)
                .toList());
        return calendarYears.assemble(y, closed, valued, notValued);
    }

    /**
     * Seeds {@link OpenYears#apartYears} for each corporation active in {@code y} that isn't already open from the prior
     * calendar year (first year of the plan, or a year after in-step execution).
     */
    private void seedApartYears(Year y, List<Corporation> corporations) {
        for (var c : corporations) {
            var id = c.getId();
            var open = yearsOpen.findApartYear(id);
            var state = getRequired(states, id);
            var lastClosed = state.lastClosed();
            if (lastClosed != null
                    && !state.closes().isAfter(lastClosed.taxYear().end())) {
                if (open == null || open.end().isBefore(y.atDay(1))) {
                    open = TaxationYears.nextAfterClosing(c, lastClosed.taxYear());
                }
            } else if (open == null) {
                open = taxationYears.filedTaxYear(id, c.taxYearContaining(timeline.startDate()));
            } else if (open.end().isBefore(y.atDay(1))) {
                // Its years since run in step with the household (startHouseholdYear), not here.
                open = taxationYears.filedTaxYear(id, taxationYears.taxYear(id, y));
            }
            yearsOpen.openApart(id, open);
        }
    }

    /**
     * The cohorts of the open years given ({@code openYears}: each corporation's) ending in the calendar year, in
     * the order of their last days: the years ending on one day, and each closing in the earliest cohort ending on
     * or after its day, else its year end's (DefaultCorporateProjector.cohorts).
     */
    List<List<Corporation>> cohorts(Year y, List<Corporation> corporations) {
        var lastDays = new LinkedHashMap<Corporation, LocalDate>();
        var yearEnds = new HashMap<Corporation, LocalDate>();
        for (var c : corporations) {
            var id = c.getId();
            var open = yearsOpen.findApartYear(id);
            if (open == null) {
                continue;
            }
            var last = events.findClosing(id).filter(open::contains).orElse(open.end());
            if (Year.from(last).isAfter(y)) {
                continue;
            }
            lastDays.put(c, last);
            yearEnds.put(c, open.end());
        }
        return cohorts(lastDays, yearEnds);
    }

    List<CorporationsYear> runTo(LocalDate windUpDay, List<CorporateFlow.Scheduled> flows) {
        if (ranTo != null) {
            if (!ranTo.equals(windUpDay)) {
                throw new IllegalStateException("Already run to a wind-up on " + ranTo);
            }
            return Collections.unmodifiableList(ranToYears);
        }
        ranTo = windUpDay;
        LocalDate dayAfterLast = timeline.getLastYear().plusYears(1).atDay(1);
        if (windUpDay.equals(dayAfterLast) && flows.isEmpty()) {
            return Collections.unmodifiableList(ranToYears);
        }
        seedApartFromOpenYears();
        Year endYear = Year.from(windUpDay);
        for (Year y = timeline.getLastYear().plusYears(1); !y.isAfter(endYear); y = y.plusYears(1)) {
            Year year = y;
            var inYear =
                    flows.stream().filter(f -> Year.from(f.date()).equals(year)).toList();
            if (y.equals(endYear) && windUpDay.equals(y.atDay(1)) && inYear.isEmpty()) {
                break;
            }
            if (y.isBefore(endYear)) {
                var corps = taxationYears.corporationsIn(y);
                var ord = this.order.stream().filter(corps::contains).toList();
                if (corps.isEmpty()) {
                    ranToYears.add(calendarYears.assemble(y, List.of()));
                } else {
                    loanBook.prepareYear(y, null);
                    ranToYears.add(apart(y, corps, ord, inYear, Map.of(), LoansNotRepaid.NONE));
                }
            } else {
                ranToYears.add(runToFinalYear(y, windUpDay, inYear));
            }
        }
        return Collections.unmodifiableList(ranToYears);
    }

    /**
     * Prepares {@link OpenYears#apartYears} and {@link #carried} from any open taxation years left at the end of the plan
     * (whether the plan ran in step or apart), so {@link #runTo} can step cohorts across year ends cleanly.
     */
    private void seedApartFromOpenYears() {
        var extraCarried = new ArrayList<>(carried);
        var seen = new LinkedHashSet<CorporateFlow.Scheduled>(extraCarried);
        for (var c : corporations) {
            var id = c.getId();
            var open = yearsOpen.find(id);
            if (open != null) {
                yearsOpen.openApart(id, open.taxYear());
                for (var f : open.withCarried(List.of())) {
                    if (seen.add(f)) {
                        extraCarried.add(f);
                    }
                }
            } else if (!(yearsOpen.findApartYear(id) != null)) {
                var state = getRequired(states, id);
                var closed = state.lastClosed();
                yearsOpen.openApart(
                        id,
                        closed == null
                                ? c.taxYearContaining(timeline.startDate())
                                : (!state.closes().isAfter(closed.taxYear().end())
                                        ? TaxationYears.nextAfterClosing(c, closed.taxYear())
                                        : c.taxYearAfter(closed.taxYear())));
            }
        }
        carried = List.copyOf(extraCarried);
    }

    /**
     * The calendar year holding {@code windUpDay} in a fiscal-year plan: closes every cohort whose taxation year
     * ends strictly before {@code windUpDay} in ascending order, then closes every remaining living corporation
     * whose first taxation year in {@code y} starts on or before {@code windUpDay} on {@code windUpDay} (reassessing
     * earlier cohorts across year ends on the calendar year's agreement), and finally closes on {@code windUpDay}
     * any corporation whose second taxation year in {@code y} starts on or before {@code windUpDay} (with the
     * already-closed associates as fixed outside associates).
     */
    private CorporationsYear runToFinalYear(Year y, LocalDate windUpDay, List<CorporateFlow.Scheduled> flows) {
        var corps = taxationYears.corporationsIn(y);
        var ord = this.order.stream().filter(corps::contains).toList();
        if (corps.isEmpty()) {
            return calendarYears.assemble(y, List.of());
        }
        loanBook.prepareYear(y, windUpDay);
        var all = new ArrayList<>(carried);
        all.addAll(flows);
        var closed = new ArrayList<ClosedCohort>();
        var closedInY = new HashSet<CorporationId>();
        while (true) {
            LocalDate earliest = null;
            for (var c : corps) {
                var id = c.getId();
                if (getRequired(states, id)
                        .closes()
                        .isBefore(yearsOpen.apartYear(id).start())) {
                    continue;
                }
                LocalDate end = yearsOpen.apartYear(id).end();
                if (end.isBefore(windUpDay) && (earliest == null || end.isBefore(earliest))) {
                    earliest = end;
                }
            }
            if (earliest == null) {
                break;
            }
            LocalDate day = earliest;
            var cohort = corps.stream()
                    .filter(c -> {
                        var taxYear = yearsOpen.apartYear(c.getId());
                        return !getRequired(states, c.getId()).closes().isBefore(taxYear.start())
                                && taxYear.end().equals(day);
                    })
                    .toList();
            var cohortOrder = ord.stream().filter(cohort::contains).toList();
            closed.add(cohortClosing.closeCohort(CohortClosing.CohortInputs.builder()
                    .year(y)
                    .cohort(cohort)
                    .payersFirst(cohortOrder)
                    .flows(all)
                    .paid(_ -> Map.of())
                    .opened(false)
                    .loansNotRepaid(LoansNotRepaid.NONE)
                    .build()));
            for (var c : cohort) {
                closedInY.add(c.getId());
                yearsOpen.openApart(c.getId(), c.taxYearAfter(yearsOpen.apartYear(c.getId())));
            }
        }
        var firstFinalCohort = corps.stream()
                .filter(c -> {
                    var taxYear = yearsOpen.apartYear(c.getId());
                    return !closedInY.contains(c.getId())
                            && !getRequired(states, c.getId()).closes().isBefore(taxYear.start())
                            && !taxYear.start().isAfter(windUpDay);
                })
                .toList();
        if (!firstFinalCohort.isEmpty()) {
            var finalOrder = ord.stream().filter(firstFinalCohort::contains).toList();
            closed.add(cohortClosing.closeCohort(CohortClosing.CohortInputs.builder()
                    .year(y)
                    .cohort(firstFinalCohort)
                    .payersFirst(finalOrder)
                    .flows(all)
                    .paid(_ -> Map.of())
                    .opened(false)
                    .loansNotRepaid(LoansNotRepaid.NONE)
                    .endsOn(windUpDay)
                    .build()));
        }
        var secondFinalCohort = corps.stream()
                .filter(c -> {
                    var taxYear = yearsOpen.apartYear(c.getId());
                    return closedInY.contains(c.getId())
                            && !getRequired(states, c.getId()).closes().isBefore(taxYear.start())
                            && !taxYear.start().isAfter(windUpDay);
                })
                .toList();
        if (!secondFinalCohort.isEmpty()) {
            var finalOrder = ord.stream().filter(secondFinalCohort::contains).toList();
            closed.add(cohortClosing.closeCohort(CohortClosing.CohortInputs.builder()
                    .year(y)
                    .cohort(secondFinalCohort)
                    .payersFirst(finalOrder)
                    .flows(all)
                    .paid(_ -> Map.of())
                    .opened(false)
                    .loansNotRepaid(LoansNotRepaid.NONE)
                    .endsOn(windUpDay)
                    .build()));
        }
        yearsOpen.dropAll();
        carried = List.of();
        return calendarYears.assemble(y, closed);
    }

    /**
     * A calendar year's cohorts from each member's last day in it, in the order of their days (design "A cohort"): the
     * years ending on one day (a member whose last day is its year end), and each closing, ending its year before its
     * year end, in the earliest of those ending on or after its day, else in its own year end's (so closings alone in
     * a year, every year ending December 31, are one cohort, as the December 31 plans' are); members of a cohort in the
     * order given.
     *
     * @param lastDays each member's last day in the year, in the plan's order
     * @param yearEnds each member's year end: its last day where it doesn't close before it
     */
    static <T> List<List<T>> cohorts(Map<T, LocalDate> lastDays, Map<T, LocalDate> yearEnds) {
        var days = new TreeSet<LocalDate>();
        lastDays.forEach((member, last) -> {
            if (last.equals(getRequired(yearEnds, member))) {
                days.add(last);
            }
        });
        var cohorts = new TreeMap<LocalDate, List<T>>();
        lastDays.forEach((member, last) -> {
            var day = days.ceiling(last);
            cohorts.computeIfAbsent(day == null ? getRequired(yearEnds, member) : day, _ -> new ArrayList<>())
                    .add(member);
        });
        return List.copyOf(cohorts.values());
    }
}
