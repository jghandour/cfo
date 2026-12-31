package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.T2Schedule53PriorYear;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/**
 * What a corporation's losses carried back (s. 111(1)(a), (b); T2 Schedule 4) change beyond the ledger's
 * ({@code CarryBackLedger}), by loss taxation year: its own pools' change, its Schedule 53 Part 2 rows, and what the
 * carry-back changed of the others' returns (a connected holder's Part IV, its share of the payer's dividend refund: s.
 * 186(1)(b)), keyed by each corporation's own {@link TaxYear}.
 */
final class LossCarryBacks {

    private final Map<TaxYear, Map<CorporationId, ReassessmentChange>> changes = new HashMap<>();
    private final Map<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>> priorYears = new HashMap<>();
    private final Map<TaxYear, Map<CorporationId, CorporationState.ByPayers>> byPayers = new HashMap<>();

    ReassessmentChange changes(TaxYear taxYear, CorporationId id) {
        return changes.getOrDefault(taxYear, Map.of()).getOrDefault(id, ReassessmentChange.NONE);
    }

    void setChanges(TaxYear taxYear, CorporationId id, ReassessmentChange change) {
        changes.computeIfAbsent(taxYear, _ -> new HashMap<>()).put(id, change);
    }

    void addChanges(TaxYear taxYear, CorporationId id, ReassessmentChange change) {
        changes.computeIfAbsent(taxYear, _ -> new HashMap<>()).merge(id, change, ReassessmentChange::plus);
    }

    /**
     * The years before whose taxable income its losses carried back reached, as the loss year's Schedule 53 Part 2 has
     * them: each trial chosen a row, a cut a row taking back what it took.
     */
    List<T2Schedule53PriorYear> priorYears(TaxYear taxYear, CorporationId id) {
        var list = priorYears.getOrDefault(taxYear, Map.of()).get(id);
        return list == null ? List.of() : List.copyOf(list);
    }

    void addPriorYear(TaxYear taxYear, CorporationId id, T2Schedule53PriorYear row) {
        priorYears
                .computeIfAbsent(taxYear, _ -> new HashMap<>())
                .computeIfAbsent(id, _ -> new ArrayList<>())
                .add(row);
    }

    CorporationState.ByPayers byPayers(TaxYear taxYear, CorporationId id) {
        return byPayers.getOrDefault(taxYear, Map.of()).getOrDefault(id, CorporationState.ByPayers.NONE);
    }

    void addByPayers(TaxYear taxYear, CorporationId other, CorporationState.ByPayers change) {
        byPayers.computeIfAbsent(taxYear, _ -> new HashMap<>()).merge(other, change, CorporationState.ByPayers::plus);
    }

    Snapshot snapshot() {
        return new Snapshot(copyNested(changes), copyPriorYears(priorYears), copyNested(byPayers));
    }

    void restore(Snapshot snapshot) {
        restoreNested(changes, snapshot.changes);
        restorePriorYears(priorYears, snapshot.priorYears);
        restoreNested(byPayers, snapshot.byPayers);
    }

    private static <V> Map<TaxYear, Map<CorporationId, V>> copyNested(Map<TaxYear, Map<CorporationId, V>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<TaxYear, Map<CorporationId, V>>(source.size());
        source.forEach((ty, byCorp) -> copy.put(ty, new HashMap<>(byCorp)));
        return copy;
    }

    private static <V> void restoreNested(
            Map<TaxYear, Map<CorporationId, V>> target, Map<TaxYear, Map<CorporationId, V>> snapshot) {
        target.clear();
        snapshot.forEach((ty, byCorp) -> target.put(ty, new HashMap<>(byCorp)));
    }

    private static Map<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>> copyPriorYears(
            Map<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>> source) {
        if (source.isEmpty()) {
            return Map.of();
        }
        var copy = new HashMap<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>>(source.size());
        source.forEach((ty, byCorp) -> {
            var inner = new HashMap<CorporationId, List<T2Schedule53PriorYear>>(byCorp.size());
            byCorp.forEach((id, list) -> inner.put(id, new ArrayList<>(list)));
            copy.put(ty, inner);
        });
        return copy;
    }

    private static void restorePriorYears(
            Map<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>> target,
            Map<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>> snapshot) {
        target.clear();
        snapshot.forEach((ty, byCorp) -> {
            var inner = new HashMap<CorporationId, List<T2Schedule53PriorYear>>(byCorp.size());
            byCorp.forEach((id, list) -> inner.put(id, new ArrayList<>(list)));
            target.put(ty, inner);
        });
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<TaxYear, Map<CorporationId, ReassessmentChange>> changes;
        private final Map<TaxYear, Map<CorporationId, List<T2Schedule53PriorYear>>> priorYears;
        private final Map<TaxYear, Map<CorporationId, CorporationState.ByPayers>> byPayers;
    }
}
