package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * The household's years assembled from the cohorts closed in them, and each as later findings reassess it.
 */
final class CalendarYears {
    private final List<Corporation> corporations;
    private final Timeline timeline;
    private final Associations associations;
    private final Map<CorporationId, CorporationState> states;
    private final TradeRecord trades;
    private final CorporateReworks reworks;
    private final InterCorporateLoanBook loanBook;
    private final TaxationYears taxationYears;

    private final List<CorporationsYear> filed = new ArrayList<>();

    CalendarYears(SimulationBooks books, TaxationYears taxationYears) {
        this.corporations = books.corporations();
        this.timeline = books.timeline();
        this.associations = books.associations();
        this.states = books.states();
        this.trades = books.trades();
        this.reworks = books.reworks();
        this.loanBook = books.loanBook();
        this.taxationYears = taxationYears;
    }

    /** The plan's years filed so far, oldest first. */
    List<CorporationsYear> filed() {
        return Collections.unmodifiableList(filed);
    }

    Snapshot snapshot() {
        return new Snapshot(List.copyOf(filed));
    }

    void restore(Snapshot snapshot) {
        filed.clear();
        filed.addAll(snapshot.filed);
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final List<CorporationsYear> filed;
    }

    /**
     * The household's year from the cohorts closed in it: each corporation's year ending in it, its inter-corporate
     * loans' year committed; filed where the plan holds the year.
     */
    CorporationsYear assemble(Year y, List<ClosedCohort> cohorts) {
        return assemble(y, cohorts, Map.of(), Map.of());
    }

    /**
     * @param valued each corporation whose year is open at the year's December 31, as valued then
     * @param notValued each such corporation not valued, with why
     */
    CorporationsYear assemble(
            Year y,
            List<ClosedCohort> cohorts,
            Map<CorporationId, CorporationsYear.Valued> valued,
            Map<CorporationId, String> notValued) {
        boolean inPlan = !y.isAfter(timeline.getLastYear());
        if (cohorts.isEmpty()) {
            loanBook.commitYear(y, _ -> false);
            var none = CorporationsYear.builder()
                    .year(y)
                    .corporations(Map.of())
                    .booked(Map.of())
                    .warnings(List.of())
                    .netTaxAsFiled(Money.ZERO)
                    .capitalDividendsPastCda(Map.of())
                    .notAtArmsLength(Map.of())
                    .nextYearNotAtArmsLength(Map.of())
                    .dividendsOnShares(Map.of())
                    .beforeClosing(Map.of())
                    .taxPayments(Map.of())
                    .retyped(Map.of())
                    .interCorporateLoans(Map.of())
                    .valued(valued)
                    .notValued(notValued)
                    .build();
            none = nextYearOf(none, y);
            if (inPlan) {
                filed.add(none);
            }
            return none;
        }
        var byId = new LinkedHashMap<CorporationId, CorporateYear>();
        var filedNetTax = new LinkedHashMap<CorporationId, Money>();
        var booked = new LinkedHashMap<CorporationId, List<CorporateFlow>>();
        var taxPayments = new LinkedHashMap<CorporationId, List<CorporateFlow>>();
        var retyped = new LinkedHashMap<CorporationId, List<Retyped>>();
        var pastCda = new LinkedHashMap<CorporationId, Map<LocalDate, Money>>();
        var beforeClosing = new LinkedHashMap<CorporationId, CorporationsYear.BeforeClosing>();
        var warnings = new ArrayList<Warning>();
        Map<CorporationId, ReassessmentChange> reassessedAcross = Map.of();
        var holderReassessedAcross = new ArrayList<CorporationsYear.HolderReassessed>();
        var firstCohorts = new ArrayList<ClosedCohort>(cohorts.size());
        var secondCohorts = new ArrayList<ClosedCohort>();
        // Apply cohorts in chronological order so each cohort's reassessments and refreshed next-year business
        // limits update earlier cohorts' rows before any later second-in-year cohort replaces a corporation's row.
        for (var cohort : cohorts) {
            boolean isSecond = cohort.corporations().keySet().stream().anyMatch(byId::containsKey);
            (isSecond ? secondCohorts : firstCohorts).add(cohort);
            cohort.corporations().forEach((id, row) -> {
                var previous = byId.get(id);
                byId.put(id, previous == null ? row : row.withEarlierYear(previous));
                filedNetTax.merge(id, row.tax().netTax(), Money::plus);
            });
            cohort.booked()
                    .forEach((id, list) -> booked.merge(id, list, (a, b) -> {
                        var merged = new ArrayList<CorporateFlow>(a.size() + b.size());
                        merged.addAll(a);
                        merged.addAll(b);
                        return List.copyOf(merged);
                    }));
            cohort.taxPayments()
                    .forEach((id, list) -> taxPayments.merge(id, list, (a, b) -> {
                        var merged = new ArrayList<CorporateFlow>(a.size() + b.size());
                        merged.addAll(a);
                        merged.addAll(b);
                        return List.copyOf(merged);
                    }));
            cohort.retyped()
                    .forEach((id, list) -> retyped.merge(id, list, (a, b) -> {
                        var merged = new ArrayList<Retyped>(a.size() + b.size());
                        merged.addAll(a);
                        merged.addAll(b);
                        return List.copyOf(merged);
                    }));
            cohort.capitalDividendsPastCda()
                    .forEach((id, map) -> pastCda.merge(id, map, (a, b) -> {
                        var merged = new TreeMap<>(a);
                        merged.putAll(b);
                        return merged;
                    }));
            beforeClosing.putAll(cohort.beforeClosing());
            warnings.addAll(cohort.warnings());
            holderReassessedAcross.addAll(cohort.holderReassessedAcross());
            if (!cohort.reassessedAcross().isEmpty()) {
                var changes = new LinkedHashMap<>(reassessedAcross);
                cohort.reassessedAcross().forEach((id, reassessed) -> {
                    var row = getRequired(byId, id);
                    var earlier = row.earlierYear();
                    if (earlier != null) {
                        byId.put(
                                id,
                                row.withEarlierYear(earlier.withTax(reassessed
                                        .tax()
                                        .withPayments(earlier.tax().payments()))));
                    } else {
                        byId.put(
                                id,
                                row.withTax(
                                        reassessed.tax().withPayments(row.tax().payments())));
                    }
                    changes.put(id, reassessed.change());
                });
                reassessedAcross = changes;
            }
            cohort.nextYearBusinessLimits().forEach((id, limit) -> {
                var row = byId.get(id);
                if (row != null) {
                    var earlier = row.earlierYear();
                    if (earlier != null) {
                        if (!earlier.tax().nextYearBusinessLimit().equals(limit)) {
                            byId.put(
                                    id,
                                    row.withEarlierYear(
                                            earlier.withTax(earlier.tax().withNextYearBusinessLimit(limit))));
                        }
                    } else if (!row.tax().nextYearBusinessLimit().equals(limit)) {
                        byId.put(id, row.withTax(row.tax().withNextYearBusinessLimit(limit)));
                    }
                }
            });
        }
        Money netTaxAsFiled = filedNetTax.values().stream().collect(Money.summing());
        var request = reworks.filed(y);
        warnings.addAll(loanBook.warnings(y));
        var taxYearById = request.getCorporations().stream()
                .collect(Collectors.toMap(CorporateTaxYear::getId, r -> r, (a, _) -> a));
        var interCorporateYears = loanBook.commitYear(y, borrowerId -> {
            var taxYear = taxYearById.get(borrowerId);
            return taxYear != null && taxYear.carriesOnPersonalServicesBusiness();
        });
        var last = CorporationsYear.builder()
                .taxPayments(taxPayments)
                .retyped(retyped)
                .year(y)
                .corporations(byId)
                .booked(booked)
                .warnings(warnings)
                .netTaxAsFiled(netTaxAsFiled)
                .reassessedAcross(reassessedAcross)
                .holderReassessedAcross(holderReassessedAcross)
                .taxRequest(request)
                .askedRequest(asked(request, firstCohorts))
                .secondYearTaxRequests(secondCohorts.stream()
                        .map(ClosedCohort::filedRequest)
                        .filter(Objects::nonNull)
                        .toList())
                .secondYearAskedRequests(secondCohorts.stream()
                        .map(ClosedCohort::askedRequest)
                        .filter(Objects::nonNull)
                        .toList())
                .capitalDividendsPastCda(pastCda)
                .notAtArmsLength(byId.entrySet().stream()
                        .collect(Collectors.toMap(
                                Map.Entry::getKey,
                                e -> associations.notAtArmsLengthPersons(
                                        e.getKey(),
                                        TaxYear.builder()
                                                .start(e.getValue().taxYearStart())
                                                .end(e.getValue().taxYearEnd())
                                                .build()),
                                (a, _) -> a,
                                LinkedHashMap::new)))
                // The day-after wind-up's year: the holdings after the year's deaths (ShareValues); a year open at
                // December 31 is that year (nextYearOf adds one valued with no row in the calendar year).
                .nextYearNotAtArmsLength(byId.keySet().stream()
                        .collect(Collectors.toMap(
                                id -> id,
                                id -> associations.notAtArmsLengthPersons(
                                        id, taxationYears.taxYear(id, y.plusYears(1))),
                                (a, _) -> a,
                                LinkedHashMap::new)))
                .dividendsOnShares(dividendsOnShares())
                .beforeClosing(beforeClosing)
                .interCorporateLoans(interCorporateYears)
                .valued(valued)
                .notValued(notValued)
                .build();
        last = nextYearOf(last, y);
        if (inPlan) {
            filed.add(last);
        }
        reworks.closed(y);
        return last;
    }

    /**
     * The year with, for each corporation valued at its December 31 that has no row in it (its first taxation year
     * in the plan still open), the persons it doesn't deal with at arm's length in that open year, the year a
     * wind-up the day after is in (nextYearNotAtArmsLength); the year itself where each valued has a row.
     */
    private CorporationsYear nextYearOf(CorporationsYear year, Year y) {
        if (year.corporations().keySet().containsAll(year.valued().keySet())) {
            return year;
        }
        var persons = new LinkedHashMap<>(year.nextYearNotAtArmsLength());
        for (var id : year.valued().keySet()) {
            persons.computeIfAbsent(
                    id,
                    valued ->
                            associations.notAtArmsLengthPersons(valued, taxationYears.taxYear(valued, y.plusYears(1))));
        }
        return year.withNextYearNotAtArmsLength(persons);
    }

    /**
     * The calendar year's request as asked: every cohort's, each member's row as its cohort asked it (with its
     * closings' wind-ups and their holders' last rows), in the order of the request as filed (CorporateReworks'
     * merge); a cohort's own where it's the year's one. The request's own fields (its year, policy and law
     * changes) are the last cohort's, and the rows each their own cohort's. While the cohorts share no group, each
     * group's rows are one cohort's ask.
     *
     * <p>A group spanning cohorts: at its last close of the calendar year the cohort's request held the members
     * that closed earlier as rows, each as it filed (ClosedCohort.filedAcross), and the calculator's agreement
     * over them all is the one every member's return is assessed on (the earlier ones reassessed where it moved
     * them). Those rows stand here for those members, in place of the rows their own cohorts asked (which carried
     * the members still to close as outside associates with the last run's percentages, or beside a stand-in row
     * this request doesn't hold): so the group's rows are the last close's request, one the calculator answered
     * whole and a caller can send, its answer each member's return as CorporationsYear's rows show it. A member
     * filed earlier is in its filed form (its wind-up gone, what it received on a winding-up given). What an
     * earlier member asked at its own year end is not kept in the response: its return as filed then is
     * netTaxAsFiled's and reassessedAcross's to tell.
     */
    private static CorporateTaxRequest asked(CorporateTaxRequest filed, List<ClosedCohort> cohorts) {
        if (cohorts.size() == 1) {
            return cohorts.getFirst().askedRequest();
        }
        var rows = new HashMap<CorporationId, CorporateTaxYear>();
        for (var cohort : cohorts) {
            cohort.askedRequest().getCorporations().forEach(r -> rows.put(r.getId(), r));
            cohort.filedAcross().forEach(r -> rows.put(r.getId(), r));
        }
        return cohorts.getLast()
                .askedRequest()
                .withCorporations(filed.getCorporations().stream()
                        .map(r -> getRequired(rows, r.getId()))
                        .toList());
    }

    /** What each corporate holder received on each payer's shares through the year, for a hypothetical wind-up. */
    private Map<CorporationId, Map<CorporationId, CorporationsYear.OnShares>> dividendsOnShares() {
        var received = new LinkedHashMap<CorporationId, Map<CorporationId, CorporationsYear.OnShares>>();
        for (var c : corporations) {
            var onShares = getRequired(states, c.getId()).dividendsOnShares();
            if (!onShares.isEmpty()) {
                received.put(c.getId(), onShares);
            }
        }
        return received;
    }

    List<CorporationsYear> years() {
        return filed.stream()
                .map(year -> {
                    var request = year.taxRequest();
                    boolean reassess = reworks.anySuperficiallyReassessedPrimary(year.year()) && request != null;
                    boolean reassessSecond = reworks.anySuperficiallyReassessedSecondYear(year.year())
                            && !year.secondYearTaxRequests().isEmpty();
                    var rows = new LinkedHashMap<CorporationId, CorporateYear>();
                    var warnings = new ArrayList<>(year.warnings());
                    boolean moved = reassess || reassessSecond;
                    for (var entry : year.corporations().entrySet()) {
                        var id = entry.getKey();
                        var row = entry.getValue();
                        var earlier = row.earlierYear();
                        if (earlier != null && reworks.isSuperficiallyReassessed(earlier.taxYear(), id)) {
                            var updated = reworks.reassessed(earlier.taxYear(), id, earlier);
                            warnings.removeAll(earlier.tax().warnings());
                            warnings.addAll(updated.tax().warnings());
                            earlier = updated;
                            row = row.withEarlierYear(updated);
                            moved = true;
                        }
                        if (reworks.isSuperficiallyReassessed(row.taxYear(), id)) {
                            var previousWarnings = row.tax().warnings();
                            row = reworks.reassessed(row.taxYear(), id, row);
                            warnings.removeAll(previousWarnings);
                            warnings.addAll(row.tax().warnings());
                            moved = true;
                        }
                        if (earlier != null) {
                            var updatedEarlier = applyTradeReworks(id, earlier);
                            if (!updatedEarlier.equals(earlier)) {
                                row = row.withEarlierYear(updatedEarlier);
                                moved = true;
                            }
                        }
                        var updatedRow = applyTradeReworks(id, row);
                        if (!updatedRow.equals(row)) {
                            row = updatedRow;
                            moved = true;
                        }
                        rows.put(id, row);
                    }
                    if (!moved) {
                        return year;
                    }
                    var now = year.withCorporations(rows)
                            .withWarnings(warnings)
                            .withCapitalDividendsPastCda(pastCdaNow(year, rows))
                            .withAsClosed(year.corporations());
                    if (reassess) {
                        now = reassessedRequests(now, reworks.requestNow(year.year(), requireNonNull(request)));
                    }
                    if (reassessSecond) {
                        now = reassessedSecondYearRequests(
                                now, reworks.secondYearRequestsNow(year.year(), year.secondYearTaxRequests()));
                    }
                    return now;
                })
                .toList();
    }

    /** The year's requests as reassessed: as filed, and as asked with its wind-ups. */
    private static CorporationsYear reassessedRequests(CorporationsYear year, CorporateTaxRequest filed) {
        var asked = year.askedRequest();
        var previous = year.taxRequest();
        return year.withTaxRequest(filed)
                .withAskedRequest(
                        asked == null
                                ? null
                                : CorporateTaxRequests.asAsked(filed, previous != null ? previous : filed, asked));
    }

    private static CorporationsYear reassessedSecondYearRequests(
            CorporationsYear year, List<CorporateTaxRequest> filedList) {
        var previousList = year.secondYearTaxRequests();
        var askedList = year.secondYearAskedRequests();
        var updatedAsked = new ArrayList<CorporateTaxRequest>(askedList.size());
        for (int i = 0; i < filedList.size(); i++) {
            var filed = filedList.get(i);
            var previous = i < previousList.size() ? previousList.get(i) : filed;
            var asked = i < askedList.size() ? askedList.get(i) : null;
            updatedAsked.add(asked == null ? filed : CorporateTaxRequests.asAsked(filed, previous, asked));
        }
        return year.withSecondYearTaxRequests(filedList).withSecondYearAskedRequests(updatedAsked);
    }

    /** Applies post-close trade/superficial-loss reworks for a single taxation-year row. */
    private CorporateYear applyTradeReworks(CorporationId id, CorporateYear row) {
        var taxYear = TaxYear.builder()
                .start(row.taxYearStart())
                .end(row.taxYearEnd())
                .build();
        var added = trades.costAddedAtEnd(id, taxYear);
        if (!added.isEmpty()) {
            row = withCostAdded(row, added, getRequired(states, id));
        }
        var intoSales = trades.costMovedIntoSales(id, taxYear);
        if (!intoSales.isEmpty()) {
            row = withGainsLess(row, intoSales);
        }
        var atEnd = trades.suspendedAtEnd(id, taxYear);
        var passedOn = trades.passedOn(id, taxYear);
        if (!atEnd.equals(row.suspendedAtYearEnd()) || !passedOn.equals(row.passedOnLosses())) {
            row = row.withSuspendedAtYearEnd(atEnd).withPassedOnLosses(passedOn);
        }
        Money suspended = trades.corporationSuspended(id, taxYear);
        var shown = suspended.isZero() ? null : suspended;
        if (!Objects.equals(shown, row.suspendedLosses())) {
            row = row.withSuspendedLosses(shown);
        }
        return row;
    }

    /**
     * The row with {@code added} in its holdings' cost base, each holding's part by its value at the cent (as
     * Portfolio.addToCostBase shares it), its accounts' and its total with them.
     */
    private static CorporateYear withCostAdded(
            CorporateYear row, Map<PropertyTrades.Held, Money> added, CorporationState state) {
        var accounts = new LinkedHashMap<>(row.accounts());
        Money total = row.adjustedCostBase();
        for (var entry : added.entrySet()) {
            var held = entry.getKey();
            var account = accounts.get(held.account());
            if (account == null || account.adjustedCostBase() == null) {
                continue;
            }
            var holdings = new LinkedHashMap<>(account.investments());
            var weights = new LinkedHashMap<InvestmentId, WorkingMoney>();
            state.investmentsOf(held.account()).stream()
                    .filter(held::holds)
                    .map(Investment::getId)
                    .filter(holdings::containsKey)
                    .forEach(id ->
                            weights.put(id, getRequired(holdings, id).value().toWorking()));
            if (weights.values().stream().noneMatch(w -> w.signum() > 0)) {
                continue;
            }
            Money shared = Money.ZERO;
            for (var part : entry.getValue().sharedAmongByFigures(weights).entrySet()) {
                var holding = getRequired(holdings, part.getKey());
                var cost = holding.adjustedCostBase();
                holdings.put(
                        part.getKey(),
                        holding.toBuilder()
                                .adjustedCostBase(cost == null ? part.getValue() : cost.plus(part.getValue()))
                                .build());
                shared = shared.plus(part.getValue());
            }
            accounts.put(
                    held.account(),
                    account.withInvestments(holdings)
                            .withAdjustedCostBase(
                                    requireNonNull(account.adjustedCostBase()).plus(shared)));
            total = total.plus(shared);
        }
        return row.withAccounts(accounts).withAdjustedCostBase(total);
    }

    /** The row with its accounts' gains realized on sales less by what went into their cost, and its total. */
    private static CorporateYear withGainsLess(CorporateYear row, Map<AccountId, Money> intoSales) {
        var accounts = new LinkedHashMap<>(row.accounts());
        Money total = Money.ZERO;
        for (var entry : intoSales.entrySet()) {
            var account = accounts.get(entry.getKey());
            var gain = account == null ? null : account.realizedGain();
            if (account == null || gain == null) {
                continue;
            }
            accounts.put(entry.getKey(), account.withRealizedGain(gain.minus(entry.getValue())));
            total = total.plus(entry.getValue());
        }
        return row.withAccounts(accounts).withRealizedGain(row.realizedGain().minus(total));
    }

    /** As reassessed where a superficial loss found since moved what's past the CDA, else as filed. */
    private Map<CorporationId, Map<LocalDate, Money>> pastCdaNow(
            CorporationsYear year, Map<CorporationId, CorporateYear> rows) {
        var past = new LinkedHashMap<CorporationId, Map<LocalDate, Money>>();
        for (var id : year.corporations().keySet()) {
            var row = getRequired(rows, id);
            var earlier = row.earlierYear();
            boolean changed = reworks.hasSuperficialCdaChange(row.taxYear(), id)
                    || (earlier != null && reworks.hasSuperficialCdaChange(earlier.taxYear(), id));
            if (!changed) {
                past.put(id, year.capitalDividendsPastCda(id));
                continue;
            }
            if (earlier == null) {
                past.put(id, CapitalDividendAccountDays.past(row.tax().excessCapitalDividendsByDay()));
            } else {
                var merged = new LinkedHashMap<>(
                        CapitalDividendAccountDays.past(earlier.tax().excessCapitalDividendsByDay()));
                CapitalDividendAccountDays.past(row.tax().excessCapitalDividendsByDay())
                        .forEach((day, excess) -> merged.merge(day, excess, Money::plus));
                past.put(id, merged);
            }
        }
        return past;
    }
}
