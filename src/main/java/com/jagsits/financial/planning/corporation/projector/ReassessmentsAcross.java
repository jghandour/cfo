package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.SafeIncome;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The returns filed on another corporation's figures before its year closed, each reassessed as that year
 * closes (ITA s. 186(1)(b), 125(3)), and what the reassessments owe until the holder's next close.
 */
final class ReassessmentsAcross {
    private final LifeEvents events;
    private final Associations associations;
    private final Map<CorporationId, CorporationState> states;
    private final CorporateReworks reworks;
    private final LastRunPools elections;
    private final TaxationYears taxationYears;
    private final OpenYears yearsOpen;

    /**
     * By payer, the holders' returns filed on its open year's figures (s. 186(1)(b), its year ending on another
     * day and not yet closed), each reassessed as that year closes.
     */
    private final Map<CorporationId, List<HolderFiledAcross>> holdersFiledAcross = new HashMap<>();

    /**
     * By payer, the corporate trust beneficiaries whose returns filed on its still-open taxation year's figures
     * (s. 104(19), s. 186(1)(b)), each reassessed as that payer taxation year closes.
     */
    private final Map<CorporationId, List<TrustHolderFiledAcross>> trustHoldersFiledAcross = new HashMap<>();

    /**
     * What those reassessments owe of each corporation, keyed by the reassessed return's {@link TaxYear} so a later
     * {@link CorporationState#reopened} for that taxation year can clear its closing-pool delta without double-applying
     * it.
     */
    private final Map<CorporationId, Map<TaxYear, CorporationState.ByPayers>> holdersReassessedAcross = new HashMap<>();

    ReassessmentsAcross(SimulationBooks books, TaxationYears taxationYears, OpenYears yearsOpen) {
        this.events = books.events();
        this.associations = books.associations();
        this.states = books.states();
        this.reworks = books.reworks();
        this.elections = books.elections();
        this.taxationYears = taxationYears;
        this.yearsOpen = yearsOpen;
    }

    /**
     * A holder's return filed on a payer's open year's figures.
     *
     * @param holderYear the holder's taxation year filed
     * @param paid       what the payer's run had paid it, with the figures filed on
     * @param rows       its Schedule 3 rows of them as filed
     */
    @Builder(toBuilder = true)
    private record HolderFiledAcross(
            CorporationId holderId, TaxYear holderYear, PaidAcross paid, List<TaxableDividendReceived> rows) {
        HolderFiledAcross {
            rows = List.copyOf(rows);
        }
    }

    /**
     * A corporate trust beneficiary's return filed on a still-open payer taxation year's figures (s. 104(19),
     * s. 186(1)(b)), reassessed once that payer taxation year closes.
     */
    @Builder(toBuilder = true)
    private record TrustHolderFiledAcross(
            CorporationId holderId, TaxYear holderYear, TaxYear payerYear, List<TaxableDividendReceived> rows) {
        TrustHolderFiledAcross {
            rows = List.copyOf(rows);
        }
    }

    /**
     * The cohort's members' returns filed on a payer's open year's figures ({@link AcrossYearEnds#paidAcross}), each
     * kept to be reassessed as that year closes.
     */
    void filedOnOpenPayers(CohortCounterparties.Across across, Map<CorporationId, OpenCorporateYear> open) {
        across.paid().forEach((holder, parts) -> {
            for (var part : parts) {
                if (!part.closed()) {
                    holdersFiledAcross
                            .computeIfAbsent(part.payerId(), _ -> new ArrayList<>())
                            .add(HolderFiledAcross.builder()
                                    .holderId(holder)
                                    .holderYear(getRequired(open, holder).taxYear())
                                    .paid(part)
                                    .rows(CorporateTaxRequests.receivedAcross(part, associations))
                                    .build());
                }
            }
        });
    }

    /**
     * The cohort's members' returns filed on a still-open payer taxation year's figures through a trust's
     * designation (s. 104(19)), each kept to be reassessed as that year closes.
     *
     * @param request the cohort's request as filed
     */
    void filedOnOpenTrustPayers(CorporateTaxRequest request, Map<CorporationId, OpenCorporateYear> open) {
        for (var row : request.getCorporations()) {
            var holderId = row.getId();
            var openHolder = open.get(holderId);
            if (openHolder == null) {
                continue;
            }
            var byPayerYear = new LinkedHashMap<CorporationId, Map<TaxYear, List<TaxableDividendReceived>>>();
            for (var div : row.getDividendsReceived()) {
                if (div.findDesignatedByTrustId().isEmpty() || div.findPayer().isEmpty()) {
                    continue;
                }
                var payerEnd = div.findPayer().get().findTaxYearEnd().orElse(null);
                var payerId = div.getFromCorporationId();
                if (payerEnd == null || !states.containsKey(payerId)) {
                    continue;
                }
                if (getRequired(states, payerId).closedContaining(payerEnd) != null) {
                    continue;
                }
                var payerYear = taxationYears.getCorporation(payerId).taxYearEndingIn(Year.from(payerEnd));
                byPayerYear
                        .computeIfAbsent(payerId, _ -> new LinkedHashMap<>())
                        .computeIfAbsent(payerYear, _ -> new ArrayList<>())
                        .add(div);
            }
            byPayerYear.forEach((payerId, byYear) -> byYear.forEach((payerYear, rows) -> trustHoldersFiledAcross
                    .computeIfAbsent(payerId, _ -> new ArrayList<>())
                    .add(TrustHolderFiledAcross.builder()
                            .holderId(holderId)
                            .holderYear(openHolder.taxYear())
                            .payerYear(payerYear)
                            .rows(List.copyOf(rows))
                            .build())));
        }
    }

    /**
     * The members' years just closed, each as a payer: every holder's return filed on its figures before they were
     * known (paidAcross) reassessed with its dividend refund and taxable dividends paid for the year (s. 186(1)(b))
     * and its dividends as its close leaves their types, eligible or not (a designation undone, an election under
     * s. 185.1(2): (c) deems each holder to have received the parts when the original was paid). What the holder's
     * return moves by, and its own holders' in its request, is owed with each one's next balance
     * (holdersReassessedAcross, taken at its next close). The holder's closed books hold each day's cash and
     * capital dividend (its capital dividend account by day): a payer's close paying another amount on a day, or
     * another part of it as a capital dividend, than the holder's year received throws (P3).
     */
    List<CorporationsYear.HolderReassessed> reassessHoldersAcross(Year y, List<Corporation> cohort) {
        var collected = new ArrayList<CorporationsYear.HolderReassessed>();
        for (var payer : cohort) {
            var waiting = holdersFiledAcross.remove(payer.getId());
            var trustWaiting = trustHoldersFiledAcross.remove(payer.getId());
            if (waiting == null && trustWaiting == null) {
                continue;
            }
            var closed = requireNonNull(getRequired(states, payer.getId()).lastClosed());
            if (waiting != null) {
                for (var filed : waiting) {
                    var holderId = filed.holderId();
                    if (!filed.paid()
                            .payerYear()
                            .start()
                            .equals(closed.taxYear().start())) {
                        holdersFiledAcross
                                .computeIfAbsent(payer.getId(), _ -> new ArrayList<>())
                                .add(filed);
                        continue;
                    }
                    var paid = AcrossYearEnds.paidTo(closed.booked(), payer.getId(), holderId, filed.holderYear());
                    var capitalDelta = capitalReceivedDelta(filed.paid().flows(), paid);
                    var figures = PayerYear.of(closed.assessed());
                    var safeByDay = closed.assessed().safeIncomeOnHand() == null
                            ? null
                            : AcrossYearEnds.safeIncomeByDay(AcrossYearEnds.SafeIncomeInputs.builder()
                                    .opening(
                                            closed.assessed().safeIncomeOnHand().opening())
                                    .payerBooked(closed.booked())
                                    .payerTaxableDividendsPaid(figures.getTaxableDividendsPaid())
                                    .payerId(payer.getId())
                                    .holderId(holderId)
                                    .payerYear(closed.taxYear())
                                    .holderYear(filed.holderYear())
                                    .build());
                    elections.settledPaidAcross(
                            payer.getId(),
                            holderId,
                            closed.taxYear(),
                            LastRunPools.SettledPaidAcross.builder()
                                    .flows(paid)
                                    .safeIncomeByDay(safeByDay)
                                    .build());
                    var now = CorporateTaxRequests.receivedAcross(
                            filed.paid().toBuilder()
                                    .payerYear(closed.taxYear())
                                    .flows(paid)
                                    .figures(figures)
                                    .closed(true)
                                    .safeIncomeByDay(safeByDay)
                                    .build(),
                            associations);
                    var holderTaxYear = filed.holderYear();
                    var result = reworks.reassessHolderAcross(
                            holderTaxYear, closed.taxYear().end(), holderId, filed.rows(), now, capitalDelta);
                    collected.addAll(result.reassessed());
                    result.byPayers().forEach((id, change) -> recordHolderReassessedAcross(id, holderTaxYear, change));
                }
            }
            if (trustWaiting != null) {
                var assessed = closed.assessed();
                var figures =
                        PayerYear.of(assessed).withTaxYearEnd(closed.taxYear().end());
                Money openingSafe = assessed.safeIncomeOnHand() == null
                        ? null
                        : assessed.safeIncomeOnHand().opening();
                for (var filed : trustWaiting) {
                    if (!filed.payerYear().start().equals(closed.taxYear().start())) {
                        trustHoldersFiledAcross
                                .computeIfAbsent(payer.getId(), _ -> new ArrayList<>())
                                .add(filed);
                        continue;
                    }
                    var now = filed.rows().stream()
                            .map(r -> {
                                var updated = r.withPayer(figures);
                                if (openingSafe != null) {
                                    Money taxable = r.getDividends()
                                            .eligible()
                                            .plus(r.getDividends().nonEligible());
                                    if (taxable.isPositive()) {
                                        updated = updated.withSafeIncome(SafeIncome.trustPart(
                                                openingSafe, taxable, figures.getTaxableDividendsPaid()));
                                    }
                                }
                                return updated;
                            })
                            .toList();
                    if (now.equals(filed.rows())) {
                        continue;
                    }
                    var holderTaxYear = filed.holderYear();
                    var result = reworks.reassessHolderAcross(
                            holderTaxYear,
                            closed.taxYear().end(),
                            filed.holderId(),
                            filed.rows(),
                            now,
                            Collections.emptySortedMap());
                    collected.addAll(result.reassessed());
                    result.byPayers().forEach((id, change) -> recordHolderReassessedAcross(id, holderTaxYear, change));
                }
            }
        }
        return collected;
    }

    /**
     * Day → change in capital dividends received from the payer between what the holder's closed year assumed and
     * what the payer's close actually booked (P3): empty when every day's capital dividend matches.
     */
    private static SortedMap<LocalDate, Money> capitalReceivedDelta(
            List<CorporateFlow> assumed, List<CorporateFlow> paid) {
        var before = capitalByDay(assumed);
        var after = capitalByDay(paid);
        if (before.equals(after)) {
            return Collections.emptySortedMap();
        }
        var days = new TreeSet<LocalDate>(before.keySet());
        days.addAll(after.keySet());
        var delta = new TreeMap<LocalDate, Money>();
        for (var day : days) {
            Money diff = after.getOrDefault(day, Money.ZERO).minus(before.getOrDefault(day, Money.ZERO));
            if (!diff.isZero()) {
                delta.put(day, diff);
            }
        }
        return delta;
    }

    private static Map<LocalDate, Money> capitalByDay(List<CorporateFlow> flows) {
        var byDay = new TreeMap<LocalDate, Money>();
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.Dividend d && d.type() == DividendType.CAPITAL) {
                byDay.merge(d.date(), d.amount(), Money::plus);
            }
        }
        return byDay;
    }

    private void recordHolderReassessedAcross(CorporationId id, TaxYear taxYear, CorporationState.ByPayers change) {
        var last = getRequired(states, id).lastClosed();
        if (events.findClosing(id)
                .filter(day -> last != null && last.taxYear().contains(day))
                .isPresent()) {
            // Wound up already: no later balance of its own takes the reassessment; PaymentRounds reruns from the
            // settled payer figures / group agreement so the closing return files cleanly with zero reassessment.
            return;
        }
        holdersReassessedAcross
                .computeIfAbsent(id, _ -> new LinkedHashMap<>())
                .merge(taxYear, change, CorporationState.ByPayers::plus);
    }

    void holderReassessedAcross(CorporationId holderId, TaxYear holderTaxYear, CorporationState.ByPayers change) {
        recordHolderReassessedAcross(holderId, holderTaxYear, change);
    }

    void reopenedAcross(CorporationId id, TaxYear taxYear) {
        var byYear = holdersReassessedAcross.get(id);
        if (byYear == null) {
            return;
        }
        var pending = byYear.get(taxYear);
        if (pending != null && !pending.closing().equals(ReassessmentChange.NONE)) {
            byYear.put(
                    taxYear,
                    pending.toBuilder().closing(ReassessmentChange.NONE).build());
        }
    }

    /**
     * Routes a loss carry-back's effect on another corporation: if that corporation is in the cohort closing now or
     * hasn't closed its year ending in {@code y} yet, it goes into {@code reworks.addByPayers(targetTaxYear, ...)}; if
     * its year ending in {@code y} already closed earlier, it waits in {@link #holdersReassessedAcross} for its next
     * close.
     */
    void onCarryBackOtherMoved(
            Year y,
            Map<CorporationId, OpenCorporateYear> open,
            List<Corporation> cohort,
            CorporationId other,
            CorporationState.ByPayers change) {
        var openOther = open.get(other);
        if (openOther != null && cohort.stream().anyMatch(c -> c.getId().equals(other))) {
            reworks.addByPayers(openOther.taxYear(), other, change);
            return;
        }
        var closed = getRequired(states, other).lastClosed();
        if (closed != null && closed.taxYear().endsIn().equals(y)) {
            recordHolderReassessedAcross(other, closed.taxYear(), change);
        } else {
            reworks.addByPayers(taxationYears.taxYear(other, y), other, change);
        }
    }

    /**
     * What other corporations' reworks moved of its returns, owed with the balance of the year closing: a loss
     * carried back in the calendar year (CorporateReworks.byPayers), and where a year ends on another day than
     * December 31, its returns reassessed since its last close for a payer's year closed since
     * (reassessHoldersAcross).
     */
    CorporationState.ByPayers byPayers(TaxYear taxYear, CorporationId id) {
        var own = reworks.byPayers(taxYear, id);
        var across = holdersReassessedAcross.remove(id);
        if (across == null) {
            return own;
        }
        var combined = own;
        for (var change : across.values()) {
            combined = combined.plus(change);
        }
        return combined;
    }

    Money reassessedAcrossOwing(CorporationId id) {
        var across = holdersReassessedAcross.get(id);
        if (across == null) {
            return Money.ZERO;
        }
        Money owed = Money.ZERO;
        for (var change : across.values()) {
            owed = owed.plus(change.tax());
        }
        return owed;
    }

    /**
     * Those rows' returns reassessed on the agreement the cohort filed (CorporateReworks.reassessGroupAcross); a
     * wound-up member whose return moves settles its balance on the next run when its closing year uses the
     * settled agreement.
     *
     * @param filedAcross the cohort's request's rows filed earlier in the calendar year
     * @param cohort the cohort's returns as filed
     */
    CorporateReworks.GroupReassessment reassessGroupAcross(
            Year y, List<CorporateTaxYear> filedAcross, Map<CorporationId, CorporateTax> cohort) {
        var filed = new LinkedHashMap<CorporationId, CorporateTax>();
        for (var row : filedAcross) {
            var state = getRequired(states, row.getId());
            var closed = state.closedContaining(row.findTaxYearEnd().orElse(Years.lastDay(y)));
            filed.put(
                    row.getId(),
                    requireNonNull(closed != null ? closed : state.lastClosed()).tax());
        }
        var result = reworks.reassessGroupAcross(
                y, filedAcross, filed, cohort, this::recordHolderReassessedAcross, this::reopenedAcross);
        for (var id : result.reassessed().keySet()) {
            yearsOpen.takeBegun(id);
            var open = yearsOpen.find(id);
            if (open != null) {
                var prepared = open.prepared();
                prepared.dropTaxPayments();
                if (open.key() != null) {
                    var inputs = prepared.inputs(open.withCarried(List.of()));
                    var taxPayments = prepared.taxPayments(inputs);
                    var lastRun = elections.tax(id, open.taxYear());
                    var quoteTaxPayments = lastRun == null ? taxPayments : prepared.taxPayments(inputs, lastRun);
                    open.reopened(taxPayments, quoteTaxPayments);
                } else {
                    open.reopened(List.of(), List.of());
                }
            }
            var state = getRequired(states, id);
            var closed = requireNonNull(state.lastClosed()).taxYear();
            if (events.findClosing(id).filter(closed::contains).isPresent()) {
                // Wound up in the year it filed: no later taxation year opens; PaymentRounds reruns from the
                // settled group agreement so its closing return files with zero reassessment.
                continue;
            }
            var corp = taxationYears.getCorporation(id);
            var regularNext = corp.taxYearAfter(closed);
            if (!state.closes().isBefore(regularNext.start())) {
                elections.openedWith(
                        id, taxationYears.filedTaxYear(id, regularNext), DividendRoom.openingOf(corp, state));
            }
        }
        return result;
    }

    Snapshot snapshot() {
        var reassessedCopy =
                new HashMap<CorporationId, Map<TaxYear, CorporationState.ByPayers>>(holdersReassessedAcross.size());
        holdersReassessedAcross.forEach((id, byYear) -> reassessedCopy.put(id, new LinkedHashMap<>(byYear)));
        return new Snapshot(copyListMap(holdersFiledAcross), copyListMap(trustHoldersFiledAcross), reassessedCopy);
    }

    void restore(Snapshot snapshot) {
        restoreListMap(holdersFiledAcross, snapshot.holdersFiledAcross);
        restoreListMap(trustHoldersFiledAcross, snapshot.trustHoldersFiledAcross);
        holdersReassessedAcross.clear();
        snapshot.holdersReassessedAcross.forEach(
                (id, byYear) -> holdersReassessedAcross.put(id, new LinkedHashMap<>(byYear)));
    }

    private static <V> Map<CorporationId, List<V>> copyListMap(Map<CorporationId, List<V>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<CorporationId, List<V>>(source.size());
        source.forEach((id, list) -> copy.put(id, new ArrayList<>(list)));
        return copy;
    }

    private static <V> void restoreListMap(Map<CorporationId, List<V>> target, Map<CorporationId, List<V>> snapshot) {
        target.clear();
        snapshot.forEach((id, list) -> target.put(id, new ArrayList<>(list)));
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<CorporationId, List<HolderFiledAcross>> holdersFiledAcross;
        private final Map<CorporationId, List<TrustHolderFiledAcross>> trustHoldersFiledAcross;
        private final Map<CorporationId, Map<TaxYear, CorporationState.ByPayers>> holdersReassessedAcross;
    }
}
