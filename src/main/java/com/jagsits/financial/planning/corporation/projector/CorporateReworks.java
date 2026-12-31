package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.AsAssessed;
import com.jagsits.financial.corporate.tax.ClaimsBeforeFutureTaxConsequences;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.T2Schedule53PriorYear;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.planning.common.CarriedBack;
import com.jagsits.financial.planning.common.CarryBackLedger;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.common.Losses;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.investment.TradeRecord;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What a later finding does to taxation years already filed: losses carried back (s. 111(1)(a), (b)) and taken back,
 * superficial losses found since (s. 40(2)(g)(i), s. 40(3.3)), cross-year-end group and holder reassessments, and a
 * wind-up's losses carried back. Every per-corporation ledger and reassessment map is keyed by the corporation's own
 * {@link TaxYear}, so two taxation years ending in one calendar year stay distinct at their own loss-year end dates
 * and inclusion rates.
 */
@RequiredArgsConstructor
final class CorporateReworks {

    private final CorporateTaxCalculator calculator;
    private final List<Corporation> corporations;
    private final RequestCache<CorporateTaxRequest, CorporateTaxResponse> taxCache;
    private final Map<CorporationId, CorporationState> states;
    private final TradeRecord trades;

    /**
     * Identifies one filed corporate tax request: slot {@code 0} is the calendar year's merged first-in-year group
     * request; slots {@code 1, 2, ...} are second-in-year cohort requests in closing order.
     */
    @Builder(toBuilder = true)
    record FilingKey(TaxYear calendarYear, int slot) implements Comparable<FilingKey> {

        FilingKey {
            requireNonNull(calendarYear);
        }

        static FilingKey of(TaxYear calendarYear, int slot) {
            return FilingKey.builder().calendarYear(calendarYear).slot(slot).build();
        }

        static FilingKey primary(Year year) {
            return of(TaxYear.calendar(year), 0);
        }

        Year year() {
            return calendarYear.endsIn();
        }

        @Override
        public int compareTo(FilingKey other) {
            int byYear = calendarYear.compareTo(other.calendarYear);
            return byYear != 0 ? byYear : Integer.compare(slot, other.slot);
        }
    }

    /** Filed group/cohort requests in chronological order (slot 0 primary per calendar year, slots >= 1 second-in-year). */
    private final NavigableMap<FilingKey, CorporateTaxRequest> filings = new TreeMap<>();

    /** Each corporation's filed taxation years in chronological order -> the filing holding that row. */
    private final Map<CorporationId, NavigableMap<TaxYear, FilingKey>> memberFilings = new HashMap<>();

    private final Reassessments reassessments = new Reassessments();
    private final CarryBackLedger<CorporationId, TaxYear> ledger = new CarryBackLedger<>(TaxYear::end);
    private final LossCarryBacks carryBacks = new LossCarryBacks();

    /** Corporation taxation year -> each member's CDA by day as filed. */
    private final Map<TaxYear, Map<CorporationId, CapitalDividendAccountDays>> cdaDays = new HashMap<>();

    /** Corporation taxation year -> members superficially reassessed (and those whose Part IV moved with them). */
    private final Map<TaxYear, Set<CorporationId>> superficiallyReassessed = new HashMap<>();

    /**
     * Holder taxation year -> dividends received as reassessed for a payer's taxation year closed since on another day
     * ({@link #reassessHolderAcross}), replacing those as filed on every rework of that taxation year.
     */
    private final Map<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>> receivedAcross = new HashMap<>();

    /**
     * Member taxation year -> return as last assessed by a cross-year-end holder reassessment or carry-back opening
     * change before its group's final close of the calendar year, so {@link #reassessGroupAcross} never double-counts.
     */
    private final Map<TaxYear, Map<CorporationId, CorporateTax>> assessedAcross = new HashMap<>();

    /**
     * Calendar year (as {@code TaxYear.calendar}) -> the reassessments as they stood when its group's years ending in
     * it closed (s. 249(1.1)): a valuation at its end knows nothing after it, so a wind-up then carries its loss back
     * to the years as they were.
     */
    private final Map<TaxYear, AsOf> asOf = new HashMap<>();

    /** The reassessments and the losses carried into each taxation year as they stood. */
    @Builder
    private record AsOf(Reassessments reassessments, Map<TaxYear, Map<CorporationId, CarriedBack>> carriedIn) {
        AsOf {
            carriedIn = Maps.copyOf(carriedIn);
        }
    }

    /**
     * Its members' first-in-year rows as their years settled on them, merged into the calendar year's primary request
     * beside those of its members filed before them.
     */
    void file(Year year, CorporateTaxRequest request) {
        var key = FilingKey.primary(year);
        filings.put(key, merged(filings.get(key), request));
        indexMembers(key, request);
    }

    void file(Map<CorporationId, TaxYear> taxYears, Map<CorporationId, CapitalDividendAccountDays> days) {
        days.forEach((id, d) -> {
            var taxYear = getRequired(taxYears, id);
            cdaDays.computeIfAbsent(taxYear, _ -> new HashMap<>()).put(id, d);
        });
    }

    /** Records (or updates with balance sheets) a second-in-year cohort's filed request and CDA days for {@code year}. */
    void fileSecondYear(
            Year year,
            Set<CorporationId> cohortIds,
            CorporateTaxRequest request,
            Map<CorporationId, TaxYear> taxYears,
            Map<CorporationId, CapitalDividendAccountDays> days) {
        var key = secondYearKey(year, cohortIds);
        filings.put(key, request);
        for (var row : request.getCorporations()) {
            if (cohortIds.contains(row.getId())) {
                memberFilings.computeIfAbsent(row.getId(), _ -> new TreeMap<>()).put(row.taxYear(year), key);
            }
        }
        days.forEach((id, d) -> {
            if (cohortIds.contains(id)) {
                cdaDays.computeIfAbsent(getRequired(taxYears, id), _ -> new HashMap<>())
                        .put(id, d);
            }
        });
    }

    private FilingKey secondYearKey(Year year, Set<CorporationId> cohortIds) {
        var cal = TaxYear.calendar(year);
        int maxSlot = 0;
        for (var entry : secondYearEntries(cal)) {
            maxSlot = Math.max(maxSlot, entry.getKey().slot());
            var existingIds = entry.getValue().getCorporations().stream()
                    .map(CorporateTaxYear::getId)
                    .filter(id -> memberFilings
                            .getOrDefault(id, new TreeMap<>())
                            .values()
                            .contains(entry.getKey()))
                    .collect(Collectors.toSet());
            if (existingIds.equals(cohortIds)) {
                return entry.getKey();
            }
        }
        return FilingKey.of(cal, maxSlot + 1);
    }

    private List<Map.Entry<FilingKey, CorporateTaxRequest>> secondYearEntries(TaxYear calendarYear) {
        var start = FilingKey.of(calendarYear, 1);
        var end = FilingKey.of(calendarYear, Integer.MAX_VALUE);
        return new ArrayList<>(filings.subMap(start, true, end, true).entrySet());
    }

    private void indexMembers(FilingKey key, CorporateTaxRequest request) {
        Year year = key.year();
        for (var row : request.getCorporations()) {
            memberFilings.computeIfAbsent(row.getId(), _ -> new TreeMap<>()).put(row.taxYear(year), key);
        }
    }

    /** The calendar year's primary request as filed, every member's first taxation year ending in it. */
    CorporateTaxRequest filed(Year year) {
        return getRequired(filings, FilingKey.primary(year));
    }

    /**
     * Whether {@code id} already has a primary filed return in {@code year} (e.g. its first of two taxation years in
     * {@code year}).
     */
    boolean hasFiled(Year year, CorporationId id) {
        var req = filings.get(FilingKey.primary(year));
        return req != null && holds(req, id);
    }

    private FilingKey filingKey(CorporationId id, TaxYear taxYear) {
        return getRequired(getRequired(memberFilings, id), taxYear);
    }

    private Optional<TaxYear> findTaxYearEndingOn(CorporationId id, LocalDate end) {
        var map = memberFilings.get(id);
        if (map == null) {
            return Optional.empty();
        }
        for (var ty : map.keySet()) {
            if (ty.end().equals(end)) {
                return Optional.of(ty);
            }
        }
        return Optional.empty();
    }

    private TaxYear taxYearEndingOn(CorporationId id, LocalDate end) {
        return findTaxYearEndingOn(id, end)
                .orElseThrow(() -> new IllegalStateException("No filed taxation year of " + id + " ending on " + end));
    }

    private TaxYear taxYearOf(FilingKey key, CorporationId id) {
        var request = getRequired(filings, key);
        return find(request, id).orElseThrow().taxYear(key.year());
    }

    /**
     * The calendar year's request holding {@code filing}'s rows and the rows filed before them of members it doesn't
     * hold, in the plan's order; {@code filing} itself where it holds every member filed.
     */
    private CorporateTaxRequest merged(@Nullable CorporateTaxRequest filed, CorporateTaxRequest filing) {
        if (filed == null || holdsEvery(filing, filed)) {
            return filing;
        }
        var rows = new ArrayList<CorporateTaxYear>();
        for (var c : corporations) {
            find(filing, c.getId()).or(() -> find(filed, c.getId())).ifPresent(rows::add);
        }
        return filing.withCorporations(rows);
    }

    private static boolean holdsEvery(CorporateTaxRequest filing, CorporateTaxRequest filed) {
        var rows = filed.getCorporations();
        for (int i = 0; i < rows.size(); i++) {
            if (!holds(filing, rows.get(i).getId())) {
                return false;
            }
        }
        return true;
    }

    private static boolean holds(CorporateTaxRequest request, CorporationId id) {
        var rows = request.getCorporations();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).getId().equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static Optional<CorporateTaxYear> find(CorporateTaxRequest request, CorporationId id) {
        var rows = request.getCorporations();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).getId().equals(id)) {
                return Optional.of(rows.get(i));
            }
        }
        return Optional.empty();
    }

    /** A member's row of the calendar year's primary request as filed; none before its year ending in it closes. */
    Optional<CorporateTaxYear> findFiled(Year year, CorporationId id) {
        var request = filings.get(FilingKey.primary(year));
        return request == null ? Optional.empty() : find(request, id);
    }

    /** Callback notified when a holder's return for {@code holderTaxYear} is reassessed across year ends. */
    @FunctionalInterface
    interface OnHolderReassessed {
        void accept(CorporationId holderId, TaxYear holderTaxYear, CorporationState.ByPayers change);
    }

    /**
     * What {@link #reassessGroupAcross} found at an associated group's last close of the calendar year: each earlier
     * member whose return moved, every earlier member's refreshed next-year business limit (Schedule 33 / s. 125(5.1)
     * over the full calendar year's group), and any holder reassessed on an earlier member's moved dividend refund.
     */
    @Builder(toBuilder = true)
    record GroupReassessment(
            Map<CorporationId, ClosedCohort.ReassessedAcross> reassessed,
            Map<CorporationId, Money> nextYearBusinessLimits,
            List<CorporationsYear.HolderReassessed> holders) {
        GroupReassessment {
            reassessed = unmodifiableMap(new LinkedHashMap<>(reassessed));
            nextYearBusinessLimits = unmodifiableMap(new LinkedHashMap<>(nextYearBusinessLimits));
            holders = List.copyOf(holders);
        }
    }

    /**
     * What {@link #reassessHolderAcross} moved: each affected corporation's balance adjustment and notices
     * ({@code byPayers}), and the provisional reassessments across year ends to carry for convergence.
     */
    @Builder(toBuilder = true)
    record HolderReassessment(
            Map<CorporationId, CorporationState.ByPayers> byPayers,
            List<CorporationsYear.HolderReassessed> reassessed) {
        HolderReassessment {
            byPayers = unmodifiableMap(new LinkedHashMap<>(byPayers));
            reassessed = List.copyOf(reassessed);
        }
    }

    /**
     * The returns of an associated group's members filed earlier in the calendar year, reassessed at the group's last
     * close of it on the agreement every member then files (s. 125(3); Schedule 23, line 050).
     */
    GroupReassessment reassessGroupAcross(
            Year year,
            List<CorporateTaxYear> filedAcross,
            Map<CorporationId, CorporateTax> filed,
            Map<CorporationId, CorporateTax> cohort,
            OnHolderReassessed onHolderReassessed,
            BiConsumer<CorporationId, TaxYear> onReopened) {
        var primary = FilingKey.primary(year);
        var asAssessed = new LinkedHashMap<>(filed);
        for (var id : filed.keySet()) {
            var memberTaxYear = taxYearOf(primary, id);
            var assessed = assessedAcross.getOrDefault(memberTaxYear, Map.of()).get(id);
            if (assessed != null) {
                asAssessed.put(id, assessed);
            }
        }
        file(year, getRequired(filings, primary).withCorporations(filedAcross));
        // Measure the Schedule 23 group agreement delta before future-tax-consequence loss carry-backs (e.g. a
        // second-in-year closing loss carried back from Year 2 to Year 1), matching asAssessed.
        var answered = taxesWithoutCarryBack(primary, asAssessed);
        boolean comparable = cohort.keySet().stream().noneMatch(id -> carriedBack(taxYearOf(primary, id), id));
        cohort.forEach((id, was) -> {
            var now = getRequired(answered, id);
            if (comparable && !now.netTax().equals(was.netTax())) {
                throw new IllegalStateException(
                        id + "'s return for " + year + " as the calendar year's request answers it"
                                + " (net tax " + now.netTax() + ") isn't the one its cohort filed (" + was.netTax()
                                + "): the group's agreement across year ends as filed can't be told, M5b");
            }
        });
        var measuredFrom = asAssessed;
        var reassessed = new LinkedHashMap<CorporationId, ClosedCohort.ReassessedAcross>();
        var nextYearLimits = new LinkedHashMap<CorporationId, Money>();
        var holders = new ArrayList<CorporationsYear.HolderReassessed>();
        filed.forEach((id, _) -> {
            var memberTaxYear = taxYearOf(primary, id);
            var was = getRequired(measuredFrom, id);
            var now = getRequired(answered, id).withoutWindUp();
            nextYearLimits.put(id, now.nextYearBusinessLimit());
            var change = requireNonNull(now.reassessed());
            if (change.netTax().isZero() && change.leavesPools()) {
                return;
            }
            var notices = new ArrayList<CorporateYear.Reassessment>();
            var notice = CorporateYear.Reassessment.between(memberTaxYear.end(), memberTaxYear.end(), was, now);
            if (notice.isAny()) {
                notices.add(notice);
            }
            if (!notice.dividendRefund().isZero()) {
                reassessHoldersOnFigures(
                        PayerFigures.builder()
                                .taxYear(memberTaxYear)
                                .found(memberTaxYear.end())
                                .payer(id)
                                .was(was)
                                .now(now)
                                .build(),
                        onHolderReassessed,
                        holders);
            }
            var state = getRequired(states, id);
            var lastClosed = state.lastClosed();
            boolean closedInYear = lastClosed != null
                    && !state.closes().isAfter(lastClosed.taxYear().end());
            if (!closedInYear) {
                var regularNext = state.corporation().taxYearAfter(memberTaxYear);
                var closingDay = state.closes();
                var nextTaxYear = closingDay.isBefore(regularNext.end())
                        ? regularNext.toBuilder().end(closingDay).build()
                        : regularNext;
                carryBacks.addByPayers(
                        nextTaxYear,
                        id,
                        CorporationState.ByPayers.builder()
                                .tax(change.netTax())
                                .closing(ReassessmentChange.NONE)
                                .notices(notices)
                                .build());
                state.reopened(memberTaxYear, now);
                onReopened.accept(id, memberTaxYear);
            }
            reassessed.put(
                    id,
                    ClosedCohort.ReassessedAcross.builder()
                            .tax(now.withReassessed(null))
                            .change(change)
                            .build());
        });
        return GroupReassessment.builder()
                .reassessed(reassessed)
                .nextYearBusinessLimits(nextYearLimits)
                .holders(holders)
                .build();
    }

    @Builder(toBuilder = true)
    private record PayerFigures(
            TaxYear taxYear,
            LocalDate found,
            CorporationId payer,
            @Nullable CorporateTax was,
            CorporateTax now) {
        private PayerFigures {
            requireNonNull(taxYear);
            requireNonNull(found);
            requireNonNull(payer);
            requireNonNull(now);
        }
    }

    /**
     * When a reassessment moves a payer's dividend refund, any holder that filed on its figures for that taxation year
     * (Schedule 3 column D, payer.taxYearEnd) is reassessed with its updated refund ({@link #reassessHolderAcross}).
     * Where {@code was} is given and the payer's taxable or eligible dividends paid also moved, P4 still refuses it.
     */
    private void reassessHoldersOnFigures(
            PayerFigures figures,
            OnHolderReassessed onHolderReassessed,
            @Nullable List<CorporationsYear.HolderReassessed> collected) {
        var payerTaxYear = figures.taxYear();
        var found = figures.found();
        var payer = figures.payer();
        var was = figures.was();
        var now = figures.now();
        LocalDate payerEnd = payerTaxYear.end();
        for (var entry : nearbyFilings(payerTaxYear.endsIn())) {
            var key = entry.getKey();
            var request = entry.getValue();
            for (var c : request.getCorporations()) {
                var holderTaxYear = c.taxYear(key.year());
                var rows = receivedAcross
                        .getOrDefault(holderTaxYear, Map.of())
                        .getOrDefault(c.getId(), c.getDividendsReceived());
                var matching = new ArrayList<TaxableDividendReceived>();
                var updated = new ArrayList<TaxableDividendReceived>();
                for (var received : rows) {
                    if (matchesPayerYear(received, payer, payerEnd)) {
                        if (was != null
                                && (!now.schedule3()
                                                .taxableDividendsPaid()
                                                .equals(was.schedule3().taxableDividendsPaid())
                                        || !now.schedule3()
                                                .eligibleDividendsPaid()
                                                .equals(was.schedule3().eligibleDividendsPaid()))) {
                            throw new IllegalStateException(payer + "'s dividends paid for its year ending "
                                    + payerEnd + " moved on reassessment after " + c.getId()
                                    + " filed on its figures across year ends: P4");
                        }
                        matching.add(received);
                        var updatedPayer = PayerYear.of(now)
                                .withTaxYearEnd(received.findPayer()
                                        .get()
                                        .findTaxYearEnd()
                                        .orElse(null));
                        updated.add(received.withPayer(updatedPayer));
                    }
                }
                if (!matching.isEmpty()) {
                    var result = reassessHolderAcross(
                            holderTaxYear, found, c.getId(), matching, updated, Collections.emptySortedMap());
                    result.byPayers()
                            .forEach((holderId, change) -> onHolderReassessed.accept(holderId, holderTaxYear, change));
                    if (collected != null) {
                        collected.addAll(result.reassessed());
                    }
                }
            }
        }
    }

    /** Whether any filed return in the neighbouring calendar years holds a row on {@code payer}'s figures. */
    private boolean hasHolderOnFigures(TaxYear payerTaxYear, CorporationId payer) {
        LocalDate payerEnd = payerTaxYear.end();
        for (var entry : nearbyFilings(payerTaxYear.endsIn())) {
            var key = entry.getKey();
            for (var c : entry.getValue().getCorporations()) {
                var holderTaxYear = c.taxYear(key.year());
                var rows = receivedAcross
                        .getOrDefault(holderTaxYear, Map.of())
                        .getOrDefault(c.getId(), c.getDividendsReceived());
                for (var received : rows) {
                    if (matchesPayerYear(received, payer, payerEnd)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private List<Map.Entry<FilingKey, CorporateTaxRequest>> nearbyFilings(Year year) {
        var from = FilingKey.primary(year.minusYears(1));
        var to = FilingKey.of(TaxYear.calendar(year.plusYears(1)), Integer.MAX_VALUE);
        return new ArrayList<>(filings.subMap(from, true, to, true).entrySet());
    }

    private static boolean matchesPayerYear(
            TaxableDividendReceived received, CorporationId payer, @Nullable LocalDate payerEnd) {
        if (!received.getFromCorporationId().equals(payer)
                || received.findPayer().isEmpty()) {
            return false;
        }
        var rowsEnd = received.findPayer().get().findTaxYearEnd();
        return payerEnd == null || rowsEnd.isEmpty() || rowsEnd.get().equals(payerEnd);
    }

    /** The calendar year closed: a wind-up in the next carries its losses back to the years as they were. */
    void closed(Year year) {
        asOf.put(
                TaxYear.calendar(year),
                AsOf.builder()
                        .reassessments(reassessments.copy())
                        .carriedIn(ledger.carriedInCopy())
                        .build());
    }

    void carriedBack(TaxYear taxYear, CorporationId id, ReassessmentChange notional) {
        carryBacks.setChanges(taxYear, id, notional);
    }

    /** Its losses went back to an earlier year: the loss year is filed again with Schedule 4's and 53's requests. */
    boolean carriedBack(TaxYear taxYear, CorporationId id) {
        return ledger.carriedAny(taxYear, id)
                || !carryBacks.priorYears(taxYear, id).isEmpty();
    }

    void addByPayers(TaxYear taxYear, CorporationId id, CorporationState.ByPayers change) {
        carryBacks.addByPayers(taxYear, id, change);
    }

    CorporationState.ByPayers byPayers(TaxYear taxYear, CorporationId id) {
        return carryBacks.byPayers(taxYear, id);
    }

    /**
     * A holder's return for {@code holderTaxYear}, filed on a payer's figures before the payer's taxation year closed,
     * reassessed now that it has (s. 186(1)(b), s. 184(3)(d)(ii), s. 185.1(2)(c)).
     */
    HolderReassessment reassessHolderAcross(
            TaxYear holderTaxYear,
            LocalDate found,
            CorporationId id,
            List<TaxableDividendReceived> filed,
            List<TaxableDividendReceived> now,
            SortedMap<LocalDate, Money> capitalReceivedDelta) {
        if (filed.equals(now) && capitalReceivedDelta.isEmpty()) {
            return HolderReassessment.builder()
                    .byPayers(Map.of())
                    .reassessed(List.of())
                    .build();
        }
        var key = filingKey(id, holderTaxYear);
        var before = taxesWith(key, Map.of(), Map.of());
        if (!filed.equals(now)) {
            var byHolder = receivedAcross.computeIfAbsent(holderTaxYear, _ -> new HashMap<>());
            var received = byHolder.get(id);
            if (received == null) {
                received = find(getRequired(filings, key), id).orElseThrow().getDividendsReceived();
            }
            byHolder.put(id, replaced(received, filed, now));
        }
        if (!capitalReceivedDelta.isEmpty()) {
            var yearDays = cdaDays.get(holderTaxYear);
            if (yearDays != null && yearDays.containsKey(id)) {
                var updatedDays = new LinkedHashMap<>(yearDays);
                updatedDays.put(id, getRequired(yearDays, id).withCapitalDividendsReceived(capitalReceivedDelta));
                cdaDays.put(holderTaxYear, updatedDays);
            }
        }
        var after = taxesWith(key, Map.of(), Map.of(), before);
        var taxChanges = new LinkedHashMap<CorporationId, Money>();
        var notices = new LinkedHashMap<CorporationId, List<CorporateYear.Reassessment>>();
        var closing = new LinkedHashMap<CorporationId, ReassessmentChange>();
        booked(
                key,
                found,
                before,
                after,
                BookedTargets.builder()
                        .taxChanges(taxChanges)
                        .notices(notices)
                        .changes(closing)
                        .build());
        var moved = new LinkedHashMap<CorporationId, CorporationState.ByPayers>();
        var reassessed = new ArrayList<CorporationsYear.HolderReassessed>();
        after.forEach((c, tax) -> {
            var change = requireNonNull(tax.reassessed());
            if (!change.netTax().isZero() || !change.leavesPools()) {
                var cTaxYear = taxYearOf(key, c);
                assessedAcross.computeIfAbsent(cTaxYear, _ -> new HashMap<>()).put(c, tax.withReassessed(null));
                reassessed.add(CorporationsYear.HolderReassessed.builder()
                        .corporationId(c)
                        .taxYear(cTaxYear)
                        .change(change)
                        .build());
            }
        });
        taxChanges.forEach((c, tax) -> {
            var change = CorporationState.ByPayers.builder()
                    .tax(tax)
                    .closing(closing.getOrDefault(c, ReassessmentChange.NONE))
                    .notices(notices.getOrDefault(c, List.of()))
                    .build();
            if (!change.isNone()) {
                moved.put(c, change);
            }
        });
        notices.forEach((payer, list) -> {
            for (var notice : list) {
                var payerTaxYear = findTaxYearEndingOn(payer, notice.year()).orElse(null);
                if (payerTaxYear != null
                        && !notice.dividendRefund().isZero()
                        && hasHolderOnFigures(payerTaxYear, payer)) {
                    reassessHoldersOnFigures(
                            PayerFigures.builder()
                                    .taxYear(payerTaxYear)
                                    .found(found)
                                    .payer(payer)
                                    .was(before.get(payer))
                                    .now(getRequired(after, payer).withoutWindUp())
                                    .build(),
                            (holderId, _, change) -> moved.merge(holderId, change, CorporationState.ByPayers::plus),
                            reassessed);
                }
            }
        });
        return HolderReassessment.builder()
                .byPayers(moved)
                .reassessed(reassessed)
                .build();
    }

    /** The rows with {@code filed}'s, each once, replaced by {@code now}'s where the first of them was. */
    private static List<TaxableDividendReceived> replaced(
            List<TaxableDividendReceived> rows,
            List<TaxableDividendReceived> filed,
            List<TaxableDividendReceived> now) {
        var left = new ArrayList<>(rows);
        int at = left.size();
        for (var row : filed) {
            int k = left.indexOf(row);
            if (k < 0) {
                throw new IllegalStateException("A row filed on a payer's figures isn't among the dividends received");
            }
            left.remove(k);
            at = Math.min(at, k);
        }
        left.addAll(at, now);
        return left;
    }

    boolean isSuperficiallyReassessed(TaxYear taxYear, CorporationId id) {
        return superficiallyReassessed.getOrDefault(taxYear, Set.of()).contains(id);
    }

    boolean anySuperficiallyReassessedPrimary(Year year) {
        var request = filings.get(FilingKey.primary(year));
        if (request == null) {
            return false;
        }
        for (var row : request.getCorporations()) {
            if (isSuperficiallyReassessed(row.taxYear(year), row.getId())) {
                return true;
            }
        }
        return false;
    }

    boolean anySuperficiallyReassessedSecondYear(Year year) {
        for (var entry : secondYearEntries(TaxYear.calendar(year))) {
            for (var row : entry.getValue().getCorporations()) {
                if (isSuperficiallyReassessed(row.taxYear(year), row.getId())) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean hasSuperficialCdaChange(TaxYear taxYear, CorporationId id) {
        return cdaDaysNow(taxYear, id) != null || isSuperficiallyReassessed(taxYear, id);
    }

    List<CorporateTaxRequest> secondYearRequestsNow(Year year, List<CorporateTaxRequest> filed) {
        var entries = secondYearEntries(TaxYear.calendar(year));
        if (entries.isEmpty()) {
            return filed;
        }
        return entries.stream()
                .map(entry -> requestNow(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * Reworks a filed taxation-year row as it stands after superficial-loss reassessments and carry-back cuts.
     * Losses carried back INTO this year stay out of its row (their refund is on the loss year's row).
     */
    CorporateYear reassessed(TaxYear taxYear, CorporationId id, CorporateYear row) {
        var key = filingKey(id, taxYear);
        var own = carryBacks.changes(taxYear, id);
        var request = requestNow(key, getRequired(filings, key));
        var taxes = taxCache.answer(request).corporations();
        var tax = getRequired(taxes, id).withPayments(row.tax().payments());
        var reductions = CorporateYearReport.lossCarryBackReductions(tax, own);
        return row.withTax(tax)
                .withLossCarryBackReductions(reductions.isNone() ? null : reductions)
                .withLossCarryBack(lossCarryBackNow(taxYear, id, row.lossCarryBack()))
                .withLossCarryBackRefundRepaid(ledger.refundRepaid(taxYear, id))
                .withSchedule6Filed(row.findSchedule6Filed()
                        .map(f -> f.withCapitalProperty(
                                trades.corporationSchedule6Taken(id, taxYear).orElse(null)))
                        .orElse(null));
    }

    private @Nullable LossCarryBack lossCarryBackNow(TaxYear taxYear, CorporationId id, @Nullable LossCarryBack filed) {
        Money repaid = ledger.refundRepaid(taxYear, id);
        if (filed == null || repaid.isZero()) {
            return filed;
        }
        var now = ledger.lossCarryBack(taxYear, id, filed.refund().minus(repaid));
        return now.refund().isPositive() ? now : null;
    }

    /**
     * Carries back {@code id}'s losses for {@code lossTaxYear} (whether first or second taxation year ending in the
     * calendar year) to up to three preceding taxation years via the calculator's {@code CARRY_BACK} election (ITA s.
     * 111(1)(a), (b); T2 Schedule 4; s. 129(1); s. 186(1)(b)).
     */
    CorporationState.CarriedBack carryBack(
            TaxYear lossTaxYear,
            CorporationId id,
            CorporateTax tax,
            CorporateTaxRequest asked,
            BiConsumer<CorporationId, CorporationState.ByPayers> onOtherMoved) {
        if (!hasLoss(tax)) {
            ledger.carried(
                    lossTaxYear, id, Map.of(Losses.Type.NET_CAPITAL, Map.of(), Losses.Type.NON_CAPITAL, Map.of()));
            return CorporationState.CarriedBack.builder()
                    .lossCarryBack(LossCarryBack.builder()
                            .netCapitalLosses(Map.of())
                            .nonCapitalLosses(Map.of())
                            .refund(Money.ZERO)
                            .build())
                    .notional(ReassessmentChange.NONE)
                    .build();
        }
        var applied = applyChosen(lossTaxYear, id, asked, (row, others) -> {
            if (row != null) {
                carryBacks.addPriorYear(lossTaxYear, id, row);
            }
            others.forEach(onOtherMoved);
        });
        ledger.carried(lossTaxYear, id, applied.to());
        return CorporationState.CarriedBack.builder()
                .lossCarryBack(ledger.lossCarryBack(lossTaxYear, id, applied.refund()))
                .notional(applied.notional())
                .build();
    }

    /**
     * The loss year's rate as the earlier year's request names it (s. 111(1.1)(a) C): the loss year's own as its return
     * gives it, where it isn't the one in force for the calendar year; none otherwise.
     */
    private static @Nullable Rate namedRate(CorporateTaxRequest request, Year lossYear, CorporateTax lossTax) {
        Rate rate = lossTax.capitalGainsInclusionRate();
        return rate.equals(request.getLawChanges().capitalGainsInclusionRate(lossYear, lossTax.lawInclusionRate()))
                ? null
                : rate;
    }

    /**
     * What the losses the cohort carries back change in what each corporation owes at the year's end, worked out before
     * they're carried back so the year's balance sheet has them (s. 181.2(3)(a)); then all mutations are restored.
     */
    Map<CorporationId, Money> carryBackOwing(
            Year y,
            Map<CorporationId, OpenCorporateYear> open,
            CorporateTaxRequest request,
            CohortRounds.Computed computed,
            Set<CorporationId> reaching) {
        var asked = computed.request();
        var days = computed.cdaDays();
        var taxes = computed.response().corporations();
        int last = -1;
        for (int i = 0; i < corporations.size(); i++) {
            if (reaching.contains(corporations.get(i).getId())) {
                last = i;
            }
        }
        var searched = corporations.subList(0, last + 1).stream()
                .filter(c -> taxes.containsKey(c.getId()))
                .filter(c -> hasLoss(getRequired(taxes, c.getId())))
                .toList();
        if (searched.isEmpty()) {
            return Map.of();
        }
        var owing = new LinkedHashMap<CorporationId, Money>();
        var keptReassessments = reassessments.copy();
        var keptCarriedIn = ledger.carriedInCopy();
        var keptReceived = copyNested(receivedAcross);
        var keptAssessed = copyNested(assessedAcross);
        var keptCdaDays = copyNested(cdaDays);
        var keptFilings = new TreeMap<>(filings);
        var keptMemberFilings = copyMemberFilings(memberFilings);
        try {
            var taxYears = new LinkedHashMap<CorporationId, TaxYear>();
            open.forEach((id, o) -> taxYears.put(id, o.taxYear()));
            var secondIds = new HashSet<CorporationId>();
            for (var row : request.getCorporations()) {
                if (hasFiled(y, row.getId())) {
                    secondIds.add(row.getId());
                }
            }
            if (secondIds.size() < request.getCorporations().size()) {
                var primaryReq = secondIds.isEmpty()
                        ? request
                        : request.withCorporations(request.getCorporations().stream()
                                .filter(r -> !secondIds.contains(r.getId()))
                                .toList());
                file(y, primaryReq);
                var primaryDays = new LinkedHashMap<CorporationId, CapitalDividendAccountDays>();
                days.forEach((id, d) -> {
                    if (!secondIds.contains(id)) {
                        primaryDays.put(id, d);
                    }
                });
                file(taxYears, primaryDays);
            }
            if (!secondIds.isEmpty()) {
                fileSecondYear(y, secondIds, request, taxYears, days);
            }
            for (var c : searched) {
                var id = c.getId();
                var lossTaxYear = getRequired(open, id).taxYear();
                var applied = applyChosen(
                        lossTaxYear,
                        id,
                        asked,
                        (_, others) ->
                                others.forEach((other, change) -> owing.merge(other, change.tax(), Money::plus)));
                if (applied.refund().isPositive()) {
                    owing.merge(id, applied.refund().negate(), Money::plus);
                }
            }
        } finally {
            reassessments.restore(keptReassessments);
            ledger.restoreCarriedIn(keptCarriedIn);
            restoreNested(receivedAcross, keptReceived);
            restoreNested(assessedAcross, keptAssessed);
            restoreNested(cdaDays, keptCdaDays);
            filings.clear();
            filings.putAll(keptFilings);
            restoreMemberFilings(memberFilings, keptMemberFilings);
        }
        return owing;
    }

    private static <K, V> Map<TaxYear, Map<K, V>> copyNested(Map<TaxYear, Map<K, V>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<TaxYear, Map<K, V>>();
        source.forEach((ty, map) -> copy.put(ty, new HashMap<>(map)));
        return copy;
    }

    private static <K, V> void restoreNested(Map<TaxYear, Map<K, V>> target, Map<TaxYear, Map<K, V>> snapshot) {
        target.clear();
        snapshot.forEach((ty, map) -> target.put(ty, new HashMap<>(map)));
    }

    private static Map<CorporationId, NavigableMap<TaxYear, FilingKey>> copyMemberFilings(
            Map<CorporationId, NavigableMap<TaxYear, FilingKey>> source) {
        var copy = new HashMap<CorporationId, NavigableMap<TaxYear, FilingKey>>();
        source.forEach((id, map) -> copy.put(id, new TreeMap<>(map)));
        return copy;
    }

    private static void restoreMemberFilings(
            Map<CorporationId, NavigableMap<TaxYear, FilingKey>> target,
            Map<CorporationId, NavigableMap<TaxYear, FilingKey>> snapshot) {
        target.clear();
        snapshot.forEach((id, map) -> target.put(id, new TreeMap<>(map)));
    }

    /**
     * Runs the corporate tax calculator's {@code CARRY_BACK} election ({@code MOST_TAX_A_DOLLAR_FIRST}) for {@code id}
     * alone on {@code lossTaxYear} and applies its reassessed preceding years and loss-year opening changes directly
     * from the response without replaying the chosen years.
     */
    private ChosenApplied applyChosen(
            TaxYear lossTaxYear,
            CorporationId id,
            CorporateTaxRequest askedOverlay,
            BiConsumer<@Nullable T2Schedule53PriorYear, Map<CorporationId, CorporationState.ByPayers>> onApplied) {
        var lossKey = filingKey(id, lossTaxYear);
        var baseRequest = withAskedOverlay(requestWith(lossKey, Map.of(), Map.of(), Map.of()), askedOverlay);
        var lossRow = find(baseRequest, id).orElseThrow();
        var preceding = precedingTaxYears(id, lossTaxYear, lossRow);
        var precedingRequests = filedBefore(preceding, baseRequest);
        if (precedingRequests.isEmpty()) {
            return ChosenApplied.NONE;
        }
        var nil = com.jagsits.financial.corporate.tax.CarryBack.builder()
                .nonCapitalLossToFirstYear(Money.ZERO)
                .nonCapitalLossToSecondYear(Money.ZERO)
                .nonCapitalLossToThirdYear(Money.ZERO)
                .capitalLossToFirstYear(Money.ZERO)
                .capitalLossToSecondYear(Money.ZERO)
                .capitalLossToThirdYear(Money.ZERO)
                .build();
        var asked = baseRequest
                .withCorporations(baseRequest.getCorporations().stream()
                        .map(c -> c.withClaims(c.getClaims()
                                .withCarryBack(
                                        c.getId().equals(id)
                                                ? com.jagsits.financial.corporate.tax.CarryBack.builder()
                                                        .build()
                                                : nil)))
                        .toList())
                .withPrecedingYears(precedingRequests);
        var optimized = calculator.optimized(asked);
        var elected = optimized.request().request();
        var response = optimized.result();
        var carryBack = find(elected, id).orElseThrow().getClaims().getCarryBack();
        var capital = CarryBackLedger.byYear(
                preceding,
                List.of(
                        carryBack.findNetCapitalLossToFirstYear().orElse(Money.ZERO),
                        carryBack.findNetCapitalLossToSecondYear().orElse(Money.ZERO),
                        carryBack.findNetCapitalLossToThirdYear().orElse(Money.ZERO)));
        var nonCapital = CarryBackLedger.byYear(
                preceding,
                List.of(
                        carryBack.findNonCapitalLossToFirstYear().orElse(Money.ZERO),
                        carryBack.findNonCapitalLossToSecondYear().orElse(Money.ZERO),
                        carryBack.findNonCapitalLossToThirdYear().orElse(Money.ZERO)));
        if (capital.isEmpty() && nonCapital.isEmpty()) {
            return ChosenApplied.NONE;
        }
        Rate named = namedRate(asked, lossTaxYear.endsIn(), getRequired(response.corporations(), id));
        LocalDate lossEnd = lossTaxYear.end();
        capital.forEach((earlier, used) ->
                ledger.carryIn(earlier, id, CarriedBack.of(lossEnd, Losses.Type.NET_CAPITAL.losses(used), named)));
        nonCapital.forEach((earlier, used) ->
                ledger.carryIn(earlier, id, CarriedBack.of(lossEnd, Losses.Type.NON_CAPITAL.losses(used))));
        var taxChanges = new LinkedHashMap<CorporationId, Money>();
        var notices = new LinkedHashMap<CorporationId, List<CorporateYear.Reassessment>>();
        var priorRows = new ArrayList<T2Schedule53PriorYear>();
        for (var ry : response.precedingYears().reversed()) {
            ry.openingChanges().forEach((c, change) -> {
                var end = ry.taxYearEnds().get(c);
                var cTaxYear = end != null ? taxYearEndingOn(c, end) : taxYearOf(FilingKey.primary(ry.year()), c);
                reassessments.changeOpening(cTaxYear, c, change);
            });
            ry.corporations().forEach((c, r) -> taxChanges.merge(c, r.netTax(), Money::plus));
            ry.taxChanges().forEach((c, tc) -> {
                var end = ry.taxYearEnds().get(c);
                LocalDate targetEnd = end != null
                        ? end
                        : taxYearOf(FilingKey.primary(ry.year()), c).end();
                notice(
                        notices,
                        c,
                        CorporateYear.Reassessment.builder()
                                .year(targetEnd)
                                .lossYear(lossEnd)
                                .partITax(tc.partITax())
                                .partIVTax(tc.partIVTax())
                                .provincialTax(tc.provincialTax())
                                .dividendRefund(tc.dividendRefund())
                                .balance(tc.balance())
                                .build());
            });
            var row = ry.priorYears().get(id);
            if (row != null) {
                priorRows.add(row);
            }
        }
        var closing = new LinkedHashMap<CorporationId, ReassessmentChange>();
        var lossYearOpening = response.openingChanges();
        var filedRequest = getRequired(filings, lossKey);
        if (!lossYearOpening.isEmpty()) {
            var baseTaxes = taxCache.answer(baseRequest).corporations();
            var afterRequest =
                    withAskedOverlay(requestWith(lossKey, Map.of(), lossYearOpening, baseTaxes), askedOverlay);
            var afterTaxes = calculator.calculate(afterRequest).corporations();
            lossYearOpening.forEach((c, change) -> {
                if (holds(filedRequest, c)) {
                    reassessments.changeOpening(taxYearOf(lossKey, c), c, change);
                }
            });
            var filedBeforeTaxes = new LinkedHashMap<CorporationId, CorporateTax>();
            baseTaxes.forEach((c, tax) -> {
                if (holds(filedRequest, c)) {
                    filedBeforeTaxes.put(c, tax);
                }
            });
            booked(
                    lossKey,
                    lossEnd,
                    filedBeforeTaxes,
                    afterTaxes,
                    BookedTargets.builder()
                            .taxChanges(taxChanges)
                            .notices(notices)
                            .changes(closing)
                            .build());
            filedBeforeTaxes.keySet().forEach(c -> {
                var afterTax = getRequired(afterTaxes, c);
                var change = requireNonNull(afterTax.reassessed());
                if (!change.netTax().isZero() || !change.leavesPools()) {
                    assessedAcross
                            .computeIfAbsent(taxYearOf(lossKey, c), _ -> new HashMap<>())
                            .put(c, afterTax.withReassessed(null));
                }
            });
        }
        var others = new LinkedHashMap<CorporationId, CorporationState.ByPayers>();
        taxChanges.forEach((c, taxChange) -> {
            var change = CorporationState.ByPayers.builder()
                    .tax(taxChange)
                    .closing(closing.getOrDefault(c, ReassessmentChange.NONE))
                    .notices(notices.getOrDefault(c, List.of()))
                    .build();
            if (!c.equals(id) && !change.isNone()) {
                others.put(c, change);
            }
        });
        reassessHoldersForNotices(
                notices, (holderId, _, change) -> others.merge(holderId, change, CorporationState.ByPayers::plus));
        if (priorRows.isEmpty()) {
            onApplied.accept(null, others);
        } else {
            for (int i = 0; i < priorRows.size(); i++) {
                onApplied.accept(priorRows.get(i), i == 0 ? others : Map.of());
            }
        }
        var to = new EnumMap<Losses.Type, Map<TaxYear, Money>>(Losses.Type.class);
        to.put(Losses.Type.NET_CAPITAL, capital);
        to.put(Losses.Type.NON_CAPITAL, nonCapital);
        return ChosenApplied.builder()
                .to(to)
                .refund(taxChanges.getOrDefault(id, Money.ZERO).negate())
                .notional(closing.getOrDefault(id, ReassessmentChange.NONE))
                .build();
    }

    /**
     * {@code id}'s up to three preceding taxation years (offsets 1, 2, 3), matched by the calculator's own
     * {@link CorporateTaxYear#precedingTaxationYearEnds}; null for any offset before the plan started.
     */
    private List<@Nullable TaxYear> precedingTaxYears(CorporationId id, TaxYear lossTaxYear, CorporateTaxYear lossRow) {
        var ends = lossRow.precedingTaxationYearEnds(lossTaxYear.endsIn());
        var list = new ArrayList<@Nullable TaxYear>(CarryBackWindow.YEARS);
        for (var end : ends) {
            list.add(findTaxYearEndingOn(id, end).orElse(null));
        }
        return list;
    }

    /**
     * The filed preceding requests holding {@code preceding}, latest first, reworked as they now stand; any member also
     * in {@code asked} whose year in an entry does not precede its row in {@code asked} is dropped from that entry so
     * {@code ValidPrecedingYears} always holds (e.g. a mixed cohort filing a first and second year together).
     */
    private List<CorporateTaxRequest> filedBefore(List<@Nullable TaxYear> preceding, CorporateTaxRequest asked) {
        var keys = new TreeSet<FilingKey>(Comparator.reverseOrder());
        for (var ty : preceding) {
            if (ty == null) {
                continue;
            }
            for (var map : memberFilings.values()) {
                var key = map.get(ty);
                if (key != null) {
                    keys.add(key);
                }
            }
        }
        var askedById = new HashMap<CorporationId, CorporateTaxYear>();
        asked.getCorporations().forEach(c -> askedById.put(c.getId(), c));
        var result = new ArrayList<CorporateTaxRequest>(keys.size());
        for (var key : keys) {
            var reworked = reworkedRequest(key);
            var filtered = reworked.getCorporations().stream()
                    .filter(c -> {
                        var inAsked = askedById.get(c.getId());
                        return inAsked == null || inAsked.isPrecededBy(asked.getYear(), c, key.year());
                    })
                    .toList();
            if (!filtered.isEmpty()) {
                result.add(
                        filtered.size() == reworked.getCorporations().size()
                                ? reworked
                                : reworked.withCorporations(filtered));
            }
        }
        return result;
    }

    private CorporateTaxRequest reworkedRequest(FilingKey key) {
        var filed = getRequired(filings, key);
        Year year = key.year();
        return filed.withCorporations(filed.getCorporations().stream()
                .map(c -> {
                    var ty = c.taxYear(year);
                    return reworked(ty, c, ledger.carriedIn(ty, c.getId()), reassessments.openingChange(ty, c.getId()));
                })
                .toList());
    }

    @Builder
    private record ChosenApplied(
            @SharedMutable("handed to CarryBackLedger.carried, which replaces entries in place via leave()")
            Map<Losses.Type, Map<TaxYear, Money>> to,

            Money refund,
            ReassessmentChange notional) {

        static final ChosenApplied NONE = builder()
                .to(Map.of(Losses.Type.NET_CAPITAL, Map.of(), Losses.Type.NON_CAPITAL, Map.of()))
                .refund(Money.ZERO)
                .notional(ReassessmentChange.NONE)
                .build();
    }

    /**
     * Overlays {@code askedOverlay}'s outside associates and stand-ins onto {@code baseRequest} while dropping earlier
     * closed cohorts that {@code askedOverlay} already represents in {@code outsideAssociates} (3+ cohort groups, M5c).
     */
    private static CorporateTaxRequest withAskedOverlay(
            CorporateTaxRequest baseRequest, CorporateTaxRequest askedOverlay) {
        var inAsked = askedOverlay.getCorporations().stream()
                .map(CorporateTaxYear::getId)
                .collect(Collectors.toSet());
        var filtered = baseRequest.withCorporations(baseRequest.getCorporations().stream()
                .filter(c -> inAsked.contains(c.getId()))
                .toList());
        return CorporateTaxRequests.withAcross(filtered, askedOverlay);
    }

    /**
     * For every corporation whose dividend refund moved in {@code notices}, reassesses any holder that filed on its
     * figures across year ends (P4).
     */
    private void reassessHoldersForNotices(
            Map<CorporationId, List<CorporateYear.Reassessment>> notices, OnHolderReassessed onHolderReassessed) {
        var taxesByKey = new HashMap<FilingKey, Map<CorporationId, CorporateTax>>();
        notices.forEach((payer, list) -> {
            for (var notice : list) {
                var payerTaxYear = findTaxYearEndingOn(payer, notice.year()).orElse(null);
                if (payerTaxYear != null
                        && !notice.dividendRefund().isZero()
                        && hasHolderOnFigures(payerTaxYear, payer)) {
                    var key = filingKey(payer, payerTaxYear);
                    var yearTaxes = taxesByKey.computeIfAbsent(key, target -> taxesWith(target, Map.of(), Map.of()));
                    reassessHoldersOnFigures(
                            PayerFigures.builder()
                                    .taxYear(payerTaxYear)
                                    .found(notice.lossYear())
                                    .payer(payer)
                                    .now(getRequired(yearTaxes, payer).withoutWindUp())
                                    .build(),
                            onHolderReassessed,
                            null);
                }
            }
        });
    }

    /** The earlier year's row of the loss year's Schedule 53 Part 2 (s. 89(1) "general rate income pool", B). */
    private void addPriorYear(
            TaxYear lossTaxYear, TaxYear earlier, CorporationId id, CorporateTaxYear lossRow, Rework rework) {
        var row = rework.priorYears().get(id);
        if (row != null) {
            int offset = precedingOffset(id, lossTaxYear, lossRow, earlier);
            carryBacks.addPriorYear(lossTaxYear, id, row.withYearsBefore(offset));
        }
    }

    private int precedingOffset(CorporationId id, TaxYear lossTaxYear, CorporateTaxYear lossRow, TaxYear earlier) {
        var preceding = precedingTaxYears(id, lossTaxYear, lossRow);
        for (int i = 0; i < preceding.size(); i++) {
            if (earlier.equals(preceding.get(i))) {
                return i + 1;
            }
        }
        throw new IllegalStateException(earlier + " is none of " + id + "'s preceding years before " + lossTaxYear);
    }

    /**
     * The request with each corporation's carry-backs as they now stand: its Schedule 4 request (lines 901 to 953) and
     * Schedule 53 Part 2.
     */
    CorporateTaxRequest withFutureTaxConsequences(Year year, CorporateTaxRequest request) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> {
                    var ty = c.taxYear(year);
                    return c.withFutureTaxConsequences(carryBacks.priorYears(ty, c.getId()))
                            .withClaims(c.getClaims().withCarryBack(claim(ty, c.getId(), c)));
                })
                .toList());
    }

    /**
     * The loss year's Schedule 4 request to carry back what it carries to each preceding taxation year.
     */
    private com.jagsits.financial.corporate.tax.CarryBack claim(
            TaxYear taxYear, CorporationId id, CorporateTaxYear lossRow) {
        var to = ledger.carriedTo(taxYear, id);
        if (to.isEmpty()) {
            return com.jagsits.financial.corporate.tax.CarryBack.builder().build();
        }
        var preceding = precedingTaxYears(id, taxYear, lossRow);
        var nonCapital = CarryBackLedger.lines(preceding, to.getOrDefault(Losses.Type.NON_CAPITAL, Map.of()));
        var capital = CarryBackLedger.lines(preceding, to.getOrDefault(Losses.Type.NET_CAPITAL, Map.of()));
        return com.jagsits.financial.corporate.tax.CarryBack.builder()
                .nonCapitalLossToFirstYear(nonCapital.get(0).atLeastZero())
                .nonCapitalLossToSecondYear(nonCapital.get(1).atLeastZero())
                .nonCapitalLossToThirdYear(nonCapital.get(2).atLeastZero())
                .netCapitalLossToFirstYear(capital.get(0).atLeastZero())
                .netCapitalLossToSecondYear(capital.get(1).atLeastZero())
                .netCapitalLossToThirdYear(capital.get(2).atLeastZero())
                .build();
    }

    private void addOpenings(Rework rework) {
        rework.openings()
                .forEach((later, changes) ->
                        changes.forEach((c, change) -> reassessments.changeOpening(later, c, change)));
    }

    /**
     * Reworks {@code earlier} and each subsequent filed request through {@code lossTaxYear} after taking back or adding
     * a carry-back of {@code left} from {@code lossTaxYear} into {@code earlier}.
     */
    private Rework reworkThrough(
            TaxYear earlier,
            TaxYear lossTaxYear,
            CorporationId id,
            Losses.Type type,
            Money left,
            @Nullable Rate netCapitalRate) {
        var earlierKey = filingKey(id, earlier);
        var lossKey = filingKey(id, lossTaxYear);
        LocalDate lossEnd = lossTaxYear.end();
        var before = taxesWith(earlierKey, Map.of(), Map.of());
        var updated = ledger.carriedIn(earlier, id).plus(CarriedBack.of(lossEnd, type.losses(left)));
        if (type == Losses.Type.NET_CAPITAL) {
            updated = updated.withNetCapitalRate(lossEnd, netCapitalRate);
        }
        var after = taxesReplacingCarryBack(earlierKey, Map.of(id, updated), before);
        var taxChanges = new LinkedHashMap<CorporationId, Money>();
        var notices = new LinkedHashMap<CorporationId, List<CorporateYear.Reassessment>>();
        var change = new LinkedHashMap<CorporationId, ReassessmentChange>();
        var priorYears = new LinkedHashMap<CorporationId, T2Schedule53PriorYear>();
        booked(
                earlierKey,
                lossEnd,
                before,
                after,
                BookedTargets.builder()
                        .taxChanges(taxChanges)
                        .notices(notices)
                        .changes(change)
                        .build());
        before.forEach((c, filed) -> priorYears.put(c, priorYear(filed, getRequired(after, c))));
        var openings = new LinkedHashMap<TaxYear, Map<CorporationId, ReassessmentChange>>();
        for (var laterKey : filings.subMap(earlierKey, false, lossKey, true).keySet()) {
            if (change.isEmpty()) {
                break;
            }
            var laterReq = getRequired(filings, laterKey);
            var matchingOpening = new LinkedHashMap<CorporationId, ReassessmentChange>();
            for (var c : laterReq.getCorporations()) {
                var ch = change.get(c.getId());
                if (ch != null) {
                    matchingOpening.put(c.getId(), ch);
                }
            }
            if (matchingOpening.isEmpty()) {
                continue;
            }
            var laterBefore = taxesWith(laterKey, Map.of(), Map.of());
            var laterAfter = taxesWith(laterKey, Map.of(), matchingOpening, laterBefore);
            for (var c : laterReq.getCorporations()) {
                var ch = matchingOpening.get(c.getId());
                if (ch != null) {
                    openings.computeIfAbsent(c.taxYear(laterKey.year()), _ -> new LinkedHashMap<>())
                            .put(c.getId(), ch);
                }
            }
            var next = new LinkedHashMap<CorporationId, ReassessmentChange>();
            change.forEach((c, ch) -> {
                if (!matchingOpening.containsKey(c)) {
                    next.put(c, ch);
                }
            });
            booked(
                    laterKey,
                    lossEnd,
                    laterBefore,
                    laterAfter,
                    BookedTargets.builder()
                            .taxChanges(taxChanges)
                            .notices(notices)
                            .changes(next)
                            .build());
            change = next;
        }
        return Rework.builder()
                .used(used(type, getRequired(before, id), getRequired(after, id)))
                .usedAtTheLossYearsRate(
                        usedAtTheLossYearsRate(type, lossEnd, getRequired(before, id), getRequired(after, id)))
                .taxChanges(taxChanges)
                .notices(notices)
                .openings(openings)
                .closing(change)
                .priorYears(priorYears)
                .build();
    }

    /**
     * The earlier year as the loss year's Schedule 53 Part 2 has it: its taxable income, small business income and
     * aggregate investment income before the carry-back and after.
     */
    private static T2Schedule53PriorYear priorYear(CorporateTax before, CorporateTax after) {
        return T2Schedule53PriorYear.builder()
                .yearsBefore(1)
                .taxableIncomeBefore(before.taxableIncome())
                .smallBusinessIncomeBefore(before.federal().smallBusinessIncome())
                .aggregateInvestmentIncomeBefore(before.aggregateInvestmentIncome())
                .taxableIncomeAfter(after.taxableIncome())
                .smallBusinessIncomeAfter(after.federal().smallBusinessIncome())
                .aggregateInvestmentIncomeAfter(after.aggregateInvestmentIncome())
                .build();
    }

    @Builder(toBuilder = true)
    private record BookedTargets(
            @SharedMutable("accumulates reassessment results across steps")
            Map<CorporationId, Money> taxChanges,

            @SharedMutable("accumulates reassessment results across steps")
            Map<CorporationId, List<CorporateYear.Reassessment>> notices,

            @SharedMutable("accumulates reassessment results across steps")
            Map<CorporationId, ReassessmentChange> changes) {
        private BookedTargets {
            requireNonNull(taxChanges);
            requireNonNull(notices);
            requireNonNull(changes);
        }
    }

    /** Each corporation's year as reworked: its net tax's change, its notice and its pools' change. */
    private void booked(
            FilingKey key,
            LocalDate lossYearEnd,
            Map<CorporationId, CorporateTax> before,
            Map<CorporationId, CorporateTax> after,
            BookedTargets targets) {
        before.forEach((c, filed) -> {
            var reworked = getRequired(after, c);
            var reassessed = requireNonNull(reworked.reassessed());
            targets.taxChanges().merge(c, reassessed.netTax(), Money::plus);
            notice(
                    targets.notices(),
                    c,
                    CorporateYear.Reassessment.between(taxYearOf(key, c).end(), lossYearEnd, filed, reworked));
            putChange(targets.changes(), c, reassessed);
        });
    }

    private static void notice(
            Map<CorporationId, List<CorporateYear.Reassessment>> notices,
            CorporationId c,
            CorporateYear.Reassessment notice) {
        if (notice.isAny()) {
            notices.computeIfAbsent(c, _ -> new ArrayList<>()).add(notice);
        }
    }

    /** A later year's opening moves only by its RDTOH and GRIP (PoolChanges): a change that leaves them is none. */
    private static void putChange(
            Map<CorporationId, ReassessmentChange> changes, CorporationId c, ReassessmentChange change) {
        if (!change.leavesPools()) {
            changes.put(c, change);
        }
    }

    private Map<CorporationId, CorporateTax> taxesWith(
            FilingKey key, Map<CorporationId, CarriedBack> back, Map<CorporationId, ReassessmentChange> opening) {
        return calculator.calculate(requestWith(key, back, opening, Map.of())).corporations();
    }

    /** Reassessed: each return's change from {@code assessed}, as the calculator gives it. */
    private Map<CorporationId, CorporateTax> taxesWith(
            FilingKey key,
            Map<CorporationId, CarriedBack> back,
            Map<CorporationId, ReassessmentChange> opening,
            Map<CorporationId, CorporateTax> assessed) {
        return calculator
                .calculate(requestWith(key, back, opening, assessed, true))
                .corporations();
    }

    /** Reassessed for a calendar year's group agreement, before loss carry-backs into {@code key}. */
    private Map<CorporationId, CorporateTax> taxesWithoutCarryBack(
            FilingKey key, Map<CorporationId, CorporateTax> assessed) {
        return calculator
                .calculate(requestWith(key, Map.of(), Map.of(), assessed, false))
                .corporations();
    }

    /** Reassessed replacing {@code carried} for the corporations in it. */
    private Map<CorporationId, CorporateTax> taxesReplacingCarryBack(
            FilingKey key, Map<CorporationId, CarriedBack> carried, Map<CorporationId, CorporateTax> assessed) {
        var request = getRequired(filings, key);
        Year year = key.year();
        var corporations = request.getCorporations().stream()
                .map(c -> {
                    var ty = c.taxYear(year);
                    var cb = carried.getOrDefault(c.getId(), ledger.carriedIn(ty, c.getId()));
                    var now = reworked(ty, c, cb, reassessments.openingChange(ty, c.getId()));
                    var was = assessed.get(c.getId());
                    return was == null ? now : now.withAsAssessed(AsAssessed.of(was));
                })
                .toList();
        return calculator
                .calculate(withClaimsBefore(request.withCorporations(corporations)))
                .corporations();
    }

    private CorporateTaxRequest requestWith(
            FilingKey key,
            Map<CorporationId, CarriedBack> back,
            Map<CorporationId, ReassessmentChange> opening,
            Map<CorporationId, CorporateTax> assessed) {
        return requestWith(key, back, opening, assessed, true);
    }

    private CorporateTaxRequest requestWith(
            FilingKey key,
            Map<CorporationId, CarriedBack> back,
            Map<CorporationId, ReassessmentChange> opening,
            Map<CorporationId, CorporateTax> assessed,
            boolean includeCarriedIn) {
        var request = getRequired(filings, key);
        Year year = key.year();
        var corporations = request.getCorporations().stream()
                .map(c -> {
                    var ty = c.taxYear(year);
                    var carried = includeCarriedIn
                            ? ledger.carriedIn(ty, c.getId()).plus(back.getOrDefault(c.getId(), CarriedBack.NONE))
                            : CarriedBack.NONE;
                    var now = reworked(
                            ty,
                            c,
                            carried,
                            reassessments
                                    .openingChange(ty, c.getId())
                                    .plus(opening.getOrDefault(c.getId(), ReassessmentChange.NONE)));
                    var was = assessed.get(c.getId());
                    return was == null ? now : now.withAsAssessed(AsAssessed.of(was));
                })
                .toList();
        return withClaimsBefore(request.withCorporations(corporations));
    }

    CorporateTaxRequest requestNow(Year year, CorporateTaxRequest request) {
        return requestNow(FilingKey.primary(year), request);
    }

    private CorporateTaxRequest requestNow(FilingKey key, CorporateTaxRequest request) {
        Year year = key.year();
        return withClaimsBefore(request.withCorporations(request.getCorporations().stream()
                .map(c -> now(c.taxYear(year), c))
                .toList()));
    }

    /**
     * Each return receiving losses carried back with its claims as determined before them (s. 89(1) "general rate
     * income pool" A, s. 248(1) "specified future tax consequence").
     */
    private CorporateTaxRequest withClaimsBefore(CorporateTaxRequest request) {
        if (request.getCorporations().stream().noneMatch(CorporateReworks::receivesCarryBack)) {
            return request;
        }
        var before = taxCache.answer(request.withCorporations(request.getCorporations().stream()
                        .map(c -> c.toBuilder()
                                .nonCapitalLossesCarriedBack(Money.ZERO)
                                .netCapitalLossesCarriedBack(Map.of())
                                .netCapitalLossCarriedBackInclusionRates(Map.of())
                                .claimsBeforeFutureTaxConsequences(null)
                                .build())
                        .toList()))
                .corporations();
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> receivesCarryBack(c)
                        ? c.withClaimsBeforeFutureTaxConsequences(claimsOf(getRequired(before, c.getId())))
                        : c)
                .toList());
    }

    private static boolean receivesCarryBack(CorporateTaxYear c) {
        return c.getNonCapitalLossesCarriedBack().isPositive() || c.hasNetCapitalLossesCarriedBack();
    }

    private static ClaimsBeforeFutureTaxConsequences claimsOf(CorporateTax tax) {
        return ClaimsBeforeFutureTaxConsequences.builder()
                .donations(tax.schedule2().applied())
                .nonCapitalLosses(tax.schedule4().nonCapital().applied())
                .capitalLosses(tax.schedule4().capital().applied())
                .build();
    }

    private CorporateTaxYear now(TaxYear taxYear, CorporateTaxYear c) {
        var now = reworked(taxYear, c, CarriedBack.NONE, ReassessmentChange.NONE);
        var nextKey = nextFilingOf(c.getId(), taxYear);
        if (nextKey == null) {
            return now;
        }
        return find(getRequired(filings, nextKey), c.getId())
                .map(n -> now.withBalanceSheet(n.getOpening().findBalanceSheet().orElse(null)))
                .orElse(now);
    }

    private @Nullable FilingKey nextFilingOf(CorporationId id, TaxYear taxYear) {
        var map = memberFilings.get(id);
        if (map == null) {
            return null;
        }
        var next = map.higherEntry(taxYear);
        return next == null ? null : next.getValue();
    }

    private CorporateTaxYear reworked(
            TaxYear taxYear, CorporateTaxYear c, CarriedBack back, ReassessmentChange opening) {
        Money gains = reassessments.superficialGains(taxYear, c.getId());
        var days = cdaDaysNow(taxYear, c.getId());
        var base = (days == null ? c : c.withCapitalDividendAccountDays(days.days()))
                .withOpeningChanged(o -> o.withNotional(PoolChanges.rdtohMoved(o.getNotional(), opening)));
        if (!receivedAcross.isEmpty()) {
            var received = receivedAcross.getOrDefault(taxYear, Map.of()).get(c.getId());
            if (received != null) {
                base = base.withDividendsReceived(received);
            }
        }
        var carriedCapital = NetCapitalLossBalances.of(c.getNetCapitalLossesCarriedBack())
                .plus(back.netCapital())
                .balances();
        var backRates = back.netCapitalRates();
        var carriedRates = c.getNetCapitalLossCarriedBackInclusionRates();
        if (!backRates.isEmpty() || !carriedRates.isEmpty()) {
            var merged = new LinkedHashMap<LocalDate, Rate>();
            for (var lossYear : carriedCapital.keySet()) {
                Rate rate = backRates.getOrDefault(lossYear, carriedRates.get(lossYear));
                if (rate != null) {
                    merged.put(lossYear, rate);
                }
            }
            carriedRates = merged;
        }
        return base.toBuilder()
                .netCapitalLossesCarriedBack(carriedCapital)
                .netCapitalLossCarriedBackInclusionRates(carriedRates)
                .nonCapitalLossesCarriedBack(c.getNonCapitalLossesCarriedBack()
                        .plus(Money.sum(back.nonCapital().values())))
                .investmentIncome(
                        withGains(c.getInvestmentIncome(), gains, reassessments.superficialParts(taxYear, c.getId())))
                .build()
                // What the superficial losses found since move is the Act's alone (a loss deemed nil, booked in full
                // when sold; a cost base s. 53(1)(f) adds to): the statements' stay as filed.
                .withDisposalsOnTheStatements(c.disposalsOnTheStatements());
    }

    /** Its gains and their Schedule 6 parts with a change to them. */
    private static CorporateInvestmentIncome withGains(
            CorporateInvestmentIncome income, Money gains, T2Schedule6Parts parts) {
        return income.withCapitalGains(income.getCapitalGains().plus(gains))
                .withSchedule6(income.findSchedule6().map(p -> p.plus(parts)).orElse(null));
    }

    /** The gains its losses found deemed nil since the taxation year was filed add, by day (a reassessment's). */
    Optional<SortedMap<LocalDate, Money>> superficialGainsByDay(TaxYear taxYear, CorporationId id) {
        return reassessments.findSuperficialGainsByDay(taxYear, id);
    }

    @Nullable
    CapitalDividendAccountDays cdaDaysNow(TaxYear taxYear, CorporationId id) {
        return reassessments
                .findSuperficialGainsByDay(taxYear, id)
                .map(more -> getRequired(getRequired(cdaDays, taxYear), id).withLossesDenied(more))
                .orElse(null);
    }

    /**
     * The calendar year (s. 249(1.1)) the corporation's taxation year before the one ending in {@code y} ended in.
     */
    Year endedBefore(CorporationId id, Year y) {
        return Year.from(getRequired(states, id).taxYearEndingIn(y).start().minusDays(1));
    }

    /** Calendar year the taxation year immediately preceding {@code taxYear} ended in. */
    static Year endedBefore(TaxYear taxYear) {
        return Year.from(taxYear.start().minusDays(1));
    }

    /**
     * Each corporation's closed taxation years ending in the calendar year before its open year reworked with what the
     * trades since found of its superficial losses (first-in-year and second-in-year alike, each by its own
     * {@link TaxYear}).
     */
    Money reworkSuperficialLosses(
            Year y,
            Map<CorporationId, OpenCorporateYear> open,
            OnHolderReassessed onHolderReassessed,
            BiConsumer<CorporationId, TaxYear> onReopened) {
        Money moved = Money.ZERO;
        var reopened = new LinkedHashMap<CorporationId, TaxYear>();
        for (var c : corporations) {
            var id = c.getId();
            var openYear = open.get(id);
            Year ended = openYear != null ? endedBefore(openYear.taxYear()) : endedBefore(id, y);
            var corpState = getRequired(states, id);
            for (var closed : corpState.closedYears()) {
                var closedTaxYear = closed.taxYear();
                if (!closedTaxYear.endsIn().equals(ended)) {
                    continue;
                }
                if (openYear != null
                        && !closedTaxYear.end().isBefore(openYear.taxYear().start())) {
                    continue;
                }
                var key = memberFilings.getOrDefault(id, new TreeMap<>()).get(closedTaxYear);
                if (key == null) {
                    continue;
                }
                var change = trades.corporationChange(id, closedTaxYear);
                if (change.isEmpty()) {
                    continue;
                }
                var before = taxesWith(key, Map.of(), Map.of());
                reassessments.addSuperficialGains(
                        closedTaxYear,
                        id,
                        change.gains(),
                        CapitalPropertyParts.of(change.now()).minus(CapitalPropertyParts.of(change.filed())),
                        change.byDay());
                var after = taxesWith(key, Map.of(), Map.of());
                for (var entry : before.entrySet()) {
                    var memberId = entry.getKey();
                    var was = entry.getValue();
                    var now = getRequired(after, memberId);
                    boolean own = memberId.equals(id);
                    if (!own && was.equals(now)) {
                        continue;
                    }
                    var memberTaxYear = taxYearOf(key, memberId);
                    if (!now.dividendRefund()
                                    .total()
                                    .minus(was.dividendRefund().total())
                                    .isZero()
                            && hasHolderOnFigures(memberTaxYear, memberId)) {
                        reassessHoldersOnFigures(
                                PayerFigures.builder()
                                        .taxYear(memberTaxYear)
                                        .found(Years.lastDay(y))
                                        .payer(memberId)
                                        .was(was)
                                        .now(now.withoutWindUp())
                                        .build(),
                                onHolderReassessed,
                                null);
                    }
                    var state = getRequired(states, memberId);
                    Money repaid = own
                            ? notCarriedBack(closedTaxYear, memberId, now, open, reopened, onHolderReassessed)
                            : Money.ZERO;
                    if (own && repaid.isPositive()) {
                        now = getRequired(taxesWith(key, Map.of(), Map.of()), memberId);
                    }
                    state.reworked(memberTaxYear, was, now);
                    var lastClosed = state.lastClosed();
                    if (lastClosed != null && lastClosed.taxYear().equals(memberTaxYear)) {
                        reopened.put(memberId, memberTaxYear);
                    }
                    var memberOpen = open.get(memberId);
                    if (memberOpen != null) {
                        memberOpen.rerun();
                    }
                    superficiallyReassessed
                            .computeIfAbsent(memberTaxYear, _ -> new HashSet<>())
                            .add(memberId);
                    moved = moved.max(now.netTax().minus(was.netTax()).abs())
                            .max(repaid)
                            .max(Money.CENT);
                }
            }
        }
        if (!reopened.isEmpty()) {
            var reworkedByKey = new HashMap<FilingKey, Map<CorporationId, CorporateTax>>();
            reopened.forEach((id, memberTaxYear) -> {
                var key = filingKey(id, memberTaxYear);
                var now = reworkedByKey.computeIfAbsent(key, k -> taxesWith(k, Map.of(), Map.of()));
                getRequired(states, id).reopened(memberTaxYear, getRequired(now, id));
                onReopened.accept(id, memberTaxYear);
            });
        }
        return moved;
    }

    /**
     * Up to three filed years before {@code windUpYear} as they stood when {@code windUpYear - 1} closed, latest first,
     * for a wind-up's {@link CorporateTaxRequest#getPrecedingYears()}.
     */
    List<CorporateTaxRequest> precedingYears(Year windUpYear) {
        var kept = reassessments.copy();
        var keptCarriedIn = ledger.carriedInCopy();
        try {
            var then = asOf.get(TaxYear.calendar(windUpYear.minusYears(1)));
            if (then != null) {
                reassessments.restore(then.reassessments());
                ledger.restoreCarriedIn(then.carriedIn());
            }
            var from = FilingKey.primary(windUpYear.minusYears(CarryBackWindow.YEARS));
            var to = FilingKey.of(TaxYear.calendar(windUpYear.minusYears(1)), Integer.MAX_VALUE);
            var preceding = new ArrayList<CorporateTaxRequest>();
            for (var key : filings.subMap(from, true, to, true).descendingKeySet()) {
                preceding.add(reworkedRequest(key));
            }
            return preceding;
        } finally {
            reassessments.restore(kept);
            ledger.restoreCarriedIn(keptCarriedIn);
        }
    }

    /**
     * Taken back from the earlier taxation years they went to, the latest first: each of those years and the ones after
     * it reworked again, the refund they gave repaid with this year's balance and the losses back in the pools.
     */
    private Money notCarriedBack(
            TaxYear lossTaxYear,
            CorporationId id,
            CorporateTax tax,
            Map<CorporationId, OpenCorporateYear> open,
            Map<CorporationId, TaxYear> reopened,
            OnHolderReassessed onHolderReassessed) {
        var state = getRequired(states, id);
        Money repaid = Money.ZERO;
        var lossKey = filingKey(id, lossTaxYear);
        var lossReq = getRequired(filings, lossKey);
        var lossRow = find(lossReq, id).orElseThrow();
        Rate named = namedRate(lossReq, lossTaxYear.endsIn(), tax);
        LocalDate lossEnd = lossTaxYear.end();
        for (var type : Losses.Type.values()) {
            var to = ledger.carriedTo(lossTaxYear, id).getOrDefault(type, Map.of());
            Money excess = Money.sum(to.values()).minus(type.in(own(tax))).atLeastZero();
            var left = new TreeMap<>(to);
            for (var earlier : left.descendingKeySet()) {
                Money carried = getRequired(to, earlier);
                Money take = carried.min(excess);
                boolean rateChanged = type == Losses.Type.NET_CAPITAL
                        && carried.isPositive()
                        && !Objects.equals(
                                ledger.carriedIn(earlier, id).netCapitalRates().get(lossEnd), named);
                if (!take.isPositive() && !rateChanged) {
                    continue;
                }
                var rework = reworkThrough(earlier, lossTaxYear, id, type, take.negate(), named);
                ledger.takeBack(lossTaxYear, id, type, earlier, take, named);
                addOpenings(rework);
                reassessHoldersForNotices(rework.notices(), onHolderReassessed);
                carryBacks.addChanges(lossTaxYear, id, rework.closing(id));
                addPriorYear(lossTaxYear, earlier, id, lossRow, rework);
                filings.put(lossKey, withFutureTaxConsequences(lossKey.year(), getRequired(filings, lossKey)));
                Money more = rework.saving(id).negate();
                ledger.repay(lossTaxYear, id, more);
                state.notCarriedBack(more);
                rework.others(id).forEach((other, change) -> {
                    var otherState = getRequired(states, other);
                    otherState.reworkedByPayers(change);
                    var otherLast = otherState.lastClosed();
                    if (otherLast != null) {
                        reopened.put(other, otherLast.taxYear());
                    }
                    var openYear = open.get(other);
                    if (openYear != null) {
                        openYear.rerun();
                    }
                });
                left.put(earlier, getRequired(to, earlier).minus(take));
                repaid = repaid.plus(more);
                excess = excess.minus(take);
            }
            if (!left.isEmpty()) {
                ledger.leave(lossTaxYear, id, type, left);
                filings.put(lossKey, withFutureTaxConsequences(lossKey.year(), getRequired(filings, lossKey)));
            }
        }
        return repaid;
    }

    /** What the earlier year makes of the loss carried back to it, for the carry-back's choice. */
    private static Money used(Losses.Type type, CorporateTax before, CorporateTax after) {
        return switch (type) {
            case NON_CAPITAL -> after.nonCapitalLossTakenSince(before);
            case NET_CAPITAL -> after.netCapitalLossDeduction().minus(before.netCapitalLossDeduction());
        };
    }

    /**
     * What the earlier year took of the loss carried back to it, as the loss year has it: for a net capital loss, what
     * its deduction took of that loss year's balance, at the loss year's rate (the calculator's s. 111(1.1)(a) A).
     */
    private static Money usedAtTheLossYearsRate(
            Losses.Type type, LocalDate lossYearEnd, CorporateTax before, CorporateTax after) {
        return switch (type) {
            case NON_CAPITAL -> after.nonCapitalLossTakenSince(before);
            case NET_CAPITAL ->
                after.netCapitalLossesClaimed()
                        .getOrDefault(lossYearEnd, Money.ZERO)
                        .minus(before.netCapitalLossesClaimed().getOrDefault(lossYearEnd, Money.ZERO));
        };
    }

    /** A loss of its own this year, which it may carry back (s. 111(1)(a), (b)). */
    static boolean hasLoss(CorporateTax tax) {
        return tax.netCapitalLoss().isPositive() || tax.nonCapitalLoss().isPositive();
    }

    private static Losses own(CorporateTax tax) {
        return Losses.builder()
                .netCapital(tax.netCapitalLoss())
                .nonCapital(tax.nonCapitalLoss())
                .build();
    }

    @Builder(toBuilder = true)
    private record Rework(
            Money used,
            Money usedAtTheLossYearsRate,
            Map<CorporationId, Money> taxChanges,
            Map<CorporationId, List<CorporateYear.Reassessment>> notices,
            Map<TaxYear, Map<CorporationId, ReassessmentChange>> openings,
            Map<CorporationId, ReassessmentChange> closing,
            Map<CorporationId, T2Schedule53PriorYear> priorYears) {

        private Rework {
            priorYears = unmodifiableMap(new LinkedHashMap<>(priorYears));
            requireNonNull(used);
            requireNonNull(usedAtTheLossYearsRate);
            taxChanges = unmodifiableMap(new LinkedHashMap<>(taxChanges));
            var noticed = new LinkedHashMap<CorporationId, List<CorporateYear.Reassessment>>();
            notices.forEach((c, list) -> noticed.put(c, List.copyOf(list)));
            notices = unmodifiableMap(noticed);
            var copied = new LinkedHashMap<TaxYear, Map<CorporationId, ReassessmentChange>>();
            openings.forEach((ty, changes) -> copied.put(ty, unmodifiableMap(new LinkedHashMap<>(changes))));
            openings = unmodifiableMap(copied);
            closing = unmodifiableMap(new LinkedHashMap<>(closing));
        }

        Money saving(CorporationId id) {
            return taxChanges.getOrDefault(id, Money.ZERO).negate();
        }

        ReassessmentChange closing(CorporationId id) {
            return closing.getOrDefault(id, ReassessmentChange.NONE);
        }

        Map<CorporationId, CorporationState.ByPayers> others(CorporationId id) {
            var others = new LinkedHashMap<CorporationId, CorporationState.ByPayers>();
            taxChanges.forEach((c, tax) -> {
                var change = CorporationState.ByPayers.builder()
                        .tax(tax)
                        .closing(closing(c))
                        .notices(notices.getOrDefault(c, List.of()))
                        .build();
                if (!c.equals(id) && !change.isNone()) {
                    others.put(c, change);
                }
            });
            return others;
        }
    }

    Snapshot snapshot() {
        var superficialCopy = new HashMap<TaxYear, Set<CorporationId>>(superficiallyReassessed.size());
        superficiallyReassessed.forEach((ty, ids) -> superficialCopy.put(ty, new HashSet<>(ids)));
        return new Snapshot(
                new TreeMap<>(filings),
                copyMemberFilings(memberFilings),
                reassessments.copy(),
                ledger.snapshot(),
                carryBacks.snapshot(),
                copyNested(cdaDays),
                superficialCopy,
                copyReceivedAcross(receivedAcross),
                copyNested(assessedAcross),
                new HashMap<>(asOf));
    }

    void restore(Snapshot snapshot) {
        filings.clear();
        filings.putAll(snapshot.filings);
        restoreMemberFilings(memberFilings, snapshot.memberFilings);
        reassessments.restore(snapshot.reassessments);
        ledger.restore(snapshot.ledger);
        carryBacks.restore(snapshot.carryBacks);
        restoreNested(cdaDays, snapshot.cdaDays);
        superficiallyReassessed.clear();
        snapshot.superficiallyReassessed.forEach((ty, ids) -> superficiallyReassessed.put(ty, new HashSet<>(ids)));
        restoreReceivedAcross(receivedAcross, snapshot.receivedAcross);
        restoreNested(assessedAcross, snapshot.assessedAcross);
        asOf.clear();
        asOf.putAll(snapshot.asOf);
    }

    private static Map<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>> copyReceivedAcross(
            Map<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>>(source.size());
        source.forEach((ty, byCorp) -> {
            var inner = new HashMap<CorporationId, List<TaxableDividendReceived>>(byCorp.size());
            byCorp.forEach((id, list) -> inner.put(id, new ArrayList<>(list)));
            copy.put(ty, inner);
        });
        return copy;
    }

    private static void restoreReceivedAcross(
            Map<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>> target,
            Map<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>> snapshot) {
        target.clear();
        snapshot.forEach((ty, byCorp) -> {
            var inner = new HashMap<CorporationId, List<TaxableDividendReceived>>(byCorp.size());
            byCorp.forEach((id, list) -> inner.put(id, new ArrayList<>(list)));
            target.put(ty, inner);
        });
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final NavigableMap<FilingKey, CorporateTaxRequest> filings;
        private final Map<CorporationId, NavigableMap<TaxYear, FilingKey>> memberFilings;
        private final Reassessments reassessments;
        private final CarryBackLedger.Snapshot<CorporationId, TaxYear> ledger;
        private final LossCarryBacks.Snapshot carryBacks;
        private final Map<TaxYear, Map<CorporationId, CapitalDividendAccountDays>> cdaDays;
        private final Map<TaxYear, Set<CorporationId>> superficiallyReassessed;
        private final Map<TaxYear, Map<CorporationId, List<TaxableDividendReceived>>> receivedAcross;
        private final Map<TaxYear, Map<CorporationId, CorporateTax>> assessedAcross;
        private final Map<TaxYear, AsOf> asOf;
    }
}
