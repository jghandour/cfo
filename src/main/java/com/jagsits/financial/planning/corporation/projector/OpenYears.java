package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each corporation's taxation year open: in step with the household or kept open apart from it, the one
 * apart from it, one begun before its cohort closes, and the payrolls of the calendar years its days touch.
 */
final class OpenYears {
    private final List<Corporation> corporations;
    private final Market market;
    private final Timeline timeline;
    private final Map<CorporationId, CorporationState> states;
    private final RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache;
    private final InterCorporateLoanBook loanBook;
    private final CorporateHst hst;
    private final TaxationYears taxationYears;

    /** Each corporation's year open in step with the household, in the plan's order: at most one each. */
    private final Map<CorporationId, OpenYear> openYears = new LinkedHashMap<>();

    /**
     * Apart from the household: each corporation's taxation year open, its first the one holding the plan's start
     * (Corporation.taxYearContaining), then each after the one it closed (Corporation.taxYearAfter).
     */
    private final Map<CorporationId, TaxYear> apartYears = new HashMap<>();

    /** Apart: each corporation's payroll of each calendar year its open year's days touch (PayrollRemittances). */
    private final Map<CorporationId, Map<Year, CorporatePayrolls.Paid>> payrollsByYear = new HashMap<>();

    /**
     * Apart: a payer's open year begun before its cohort closes, for a holder closing earlier to read what it paid
     * through the holder's year end (paidAcross); its own close opens the year from it.
     */
    private final Map<CorporationId, OpenYear> begunApart = new HashMap<>();

    OpenYears(SimulationBooks books, TaxationYears taxationYears) {
        this.corporations = books.corporations();
        this.market = books.market();
        this.timeline = books.timeline();
        this.states = books.states();
        this.instalmentsCache = books.instalmentsCache();
        this.loanBook = books.loanBook();
        this.hst = books.hst();
        this.taxationYears = taxationYears;
    }

    /** Its year open in step or kept open apart; none where it has none. */
    @Nullable
    OpenYear find(CorporationId id) {
        return openYears.get(id);
    }

    /** Its year open, which it must have. */
    OpenYear get(CorporationId id) {
        return getRequired(openYears, id);
    }

    void open(CorporationId id, OpenYear year) {
        openYears.put(id, year);
    }

    /** Its year open taken out, its close or its drop the caller's; none where it has none. */
    @Nullable
    OpenYear take(CorporationId id) {
        return openYears.remove(id);
    }

    /** The years open, in the order they opened. */
    Collection<OpenYear> all() {
        return Collections.unmodifiableCollection(openYears.values());
    }

    Set<Map.Entry<CorporationId, OpenYear>> entries() {
        return Collections.unmodifiableSet(openYears.entrySet());
    }

    void forEach(BiConsumer<CorporationId, OpenYear> each) {
        openYears.forEach(each);
    }

    boolean isEmpty() {
        return openYears.isEmpty();
    }

    boolean hasBegunApart() {
        return !begunApart.isEmpty();
    }

    void dropAll() {
        openYears.clear();
    }

    /** Drops the years open of every corporation but these. */
    void keepOnly(Collection<CorporationId> ids) {
        openYears.keySet().retainAll(ids);
    }

    /** Apart from the household, its taxation year open, which it must have. */
    TaxYear apartYear(CorporationId id) {
        return getRequired(apartYears, id);
    }

    @Nullable
    TaxYear findApartYear(CorporationId id) {
        return apartYears.get(id);
    }

    void openApart(CorporationId id, TaxYear taxYear) {
        apartYears.put(id, taxYear);
    }

    /** Its year begun before its cohort closes; none where none was. */
    @Nullable
    OpenYear findBegun(CorporationId id) {
        return begunApart.get(id);
    }

    void begin(CorporationId id, OpenYear year) {
        begunApart.put(id, year);
    }

    /** Its year begun taken out, for its close to open from or a reassessment to drop. */
    @Nullable
    OpenYear takeBegun(CorporationId id) {
        return begunApart.remove(id);
    }

    /** Apart: its payroll of a calendar year, decided as that year's cohorts run. */
    void paid(CorporationId id, Year year, CorporatePayrolls.Paid paid) {
        payrollsByYear.computeIfAbsent(id, _ -> new HashMap<>()).put(year, paid);
    }

    /** Apart: its payrolls of the calendar years before {@code year} dropped, no year of its own open reaching them. */
    void forgetPayrollsBefore(CorporationId id, Year year) {
        var byYear = payrollsByYear.get(id);
        if (byYear != null) {
            byYear.keySet().removeIf(paidIn -> paidIn.isBefore(year));
        }
    }

    /** The first last day of the years open in step; none (the far future) where none is open. */
    LocalDate lastDayOfOpenYears() {
        var next = LocalDate.MAX;
        for (var year : openYears.values()) {
            if (year.taxYear().end().isBefore(next)) {
                next = year.taxYear().end();
            }
        }
        return next;
    }

    /**
     * The flows a corporation's open year takes of the household year's given: with those household years already
     * ended carried to it, those dated in its year, in a new list.
     */
    static List<CorporateFlow.Scheduled> flowsIn(OpenYear year, List<CorporateFlow.Scheduled> flows) {
        return new ArrayList<>(TaxationYears.datedIn(year.taxYear(), year.withCarried(flows)));
    }

    /** The payrolls of the calendar years a taxation year's days touch: the one for a year ending December 31. */
    Map<Year, CorporatePayrolls.Paid> payrollsIn(CorporationId id, TaxYear taxYear) {
        var byYear = payrollsByYear.getOrDefault(id, Map.of());
        var first = Year.from(taxYear.start());
        var last = Year.from(taxYear.end());
        if (first.equals(last)) {
            return TaxationYears.payrollsOf(byYear.get(last));
        }
        var touched = new LinkedHashMap<Year, CorporatePayrolls.Paid>();
        for (var year = first; !year.isAfter(last); year = year.plusYears(1)) {
            var p = byYear.get(year);
            if (p != null) {
                touched.put(year, p);
            }
        }
        return touched;
    }

    /**
     * A payer's open year run through a day, for a holder closing then to read what it paid it: a copy of its
     * first round as the household's days advanced it (in step) gone on with the flows known, else its first
     * round begun and run to the day; the year's own runs are left as they are. Apart from the household the year
     * is prepared here, before its cohort's close, which opens it from that (closeCohort).
     */
    CorporateYearRun runThrough(
            Corporation payer, TaxYear openYear, LocalDate through, List<CorporateFlow.Scheduled> flows) {
        var id = payer.getId();
        var state = getRequired(states, id);
        var year = openYears.get(id);
        if (year == null || !year.taxYear().equals(openYear)) {
            year = begunApart.get(id);
        }
        if (year == null || !year.taxYear().equals(openYear)) {
            year = new OpenYear(
                    openYear,
                    state.prepare(CorporationState.PrepareInputs.builder()
                            .taxYear(openYear)
                            .timeline(timeline)
                            .market(market)
                            .corporateHst(hst)
                            .hstAssociates(threshold -> taxationYears.associatesInThreshold(payer, threshold))
                            .paid(payrollsIn(id, openYear))
                            .instalmentsCache(instalmentsCache)
                            .build()));
            begunApart.put(id, year);
        }
        var prepared = year.prepared();
        var inputs = prepared.inputs(TaxationYears.datedIn(openYear, year.withCarried(flows)));
        var own = year.key();
        var key = own != null
                ? (loanBook.isEmpty()
                        ? own
                        : own.toBuilder()
                                .loanFlows(loanBook.flowsFor(id, openYear))
                                .build())
                : OpenCorporateYear.firstKey(
                        prepared.taxPayments(inputs),
                        loanBook.flowsFor(id, openYear),
                        loanBook.closingOwedByBorrower(id));
        CorporateYearRun run = null;
        var advanced = year.advanced();
        if (advanced != null) {
            var copy = advanced.copy();
            if (copy.replan(OpenCorporateYear.flows(inputs, id, key))) {
                run = copy;
            }
        }
        if (run == null) {
            run = OpenCorporateYear.begin(state, inputs, id, key);
        }
        run.advanceTo(through.plusDays(1));
        return run;
    }

    /** Refreshes cached inter-corporate loan flows on every open year that is party to a loan. */
    void refreshOpenLoanFlows() {
        if (loanBook.isEmpty() || openYears.isEmpty()) {
            return;
        }
        openYears.forEach((id, year) -> {
            if (loanBook.isParty(id)) {
                year.loanFlows(loanBook.flowsFor(id, year.taxYear()));
            }
        });
    }

    /**
     * In the plan's last calendar year, runs each corporation whose taxation year is still open past December 31
     * and that is party to an inter-corporate loan through December 31, and reconciles its booked loan payments
     * against the loan book before valuation and {@code commitYear}.
     */
    void reconcileOpenLoansAtPlanEnd(Year y, List<CorporateFlow.Scheduled> flows) {
        var lastDay = Years.lastDay(y);
        var openBooked = new LinkedHashMap<CorporationId, List<CorporateFlow>>();
        for (var c : corporations) {
            var id = c.getId();
            var year = openYears.get(id);
            if (year == null || !loanBook.isParty(id)) {
                continue;
            }
            var run = runThrough(c, year.taxYear(), lastDay, flows);
            openBooked.put(
                    id,
                    run.booked().flows().stream()
                            .filter(f -> Year.from(f.date()).equals(y))
                            .toList());
        }
        loanBook.reconcileOpenAtPlanEnd(y, openBooked);
        refreshOpenLoanFlows();
    }

    Snapshot snapshot() {
        var openCopy = new LinkedHashMap<CorporationId, OpenYear.Saved>(openYears.size());
        openYears.forEach((id, open) -> openCopy.put(id, open.save()));
        var payrollsCopy = new HashMap<CorporationId, Map<Year, CorporatePayrolls.Paid>>(payrollsByYear.size());
        payrollsByYear.forEach((id, byYear) -> payrollsCopy.put(id, new HashMap<>(byYear)));
        return new Snapshot(openCopy, new HashMap<>(apartYears), payrollsCopy);
    }

    void restore(Snapshot snapshot) {
        openYears.clear();
        snapshot.openYears.forEach((id, saved) -> openYears.put(
                id, OpenYear.fromSaved(saved, getRequired(states, id), timeline, market, instalmentsCache)));
        begunApart.clear();
        apartYears.clear();
        apartYears.putAll(snapshot.apartYears);
        payrollsByYear.clear();
        snapshot.payrollsByYear.forEach((id, byYear) -> payrollsByYear.put(id, new HashMap<>(byYear)));
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<CorporationId, OpenYear.Saved> openYears;
        private final Map<CorporationId, TaxYear> apartYears;
        private final Map<CorporationId, Map<Year, CorporatePayrolls.Paid>> payrollsByYear;
    }
}
