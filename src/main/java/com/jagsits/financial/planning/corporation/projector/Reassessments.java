package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import java.time.LocalDate;
import java.util.*;

/**
 * A taxation year's tax is worked out again from its request as filed with these and the losses carried back to it (the
 * ledger's). Gains of superficial losses found once the next year's trades were in (s. 40(3.3), (3.4)) are in all and
 * by day, for its capital dividends to be tested again (s. 83(2)(a)). Keyed by each corporation's own {@link TaxYear}.
 */
final class Reassessments {

    private final Map<TaxYear, Map<CorporationId, ReassessmentChange>> openingChanges = new HashMap<>();
    private final Map<TaxYear, Map<CorporationId, Money>> superficialGains = new HashMap<>();
    private final Map<TaxYear, Map<CorporationId, T2Schedule6Parts>> superficialParts = new HashMap<>();
    private final Map<TaxYear, Map<CorporationId, SortedMap<LocalDate, Money>>> superficialGainsByDay = new HashMap<>();

    ReassessmentChange openingChange(TaxYear taxYear, CorporationId id) {
        return openingChanges.getOrDefault(taxYear, Map.of()).getOrDefault(id, ReassessmentChange.NONE);
    }

    void changeOpening(TaxYear taxYear, CorporationId id, ReassessmentChange change) {
        openingChanges.computeIfAbsent(taxYear, _ -> new HashMap<>()).merge(id, change, ReassessmentChange::plus);
    }

    Money superficialGains(TaxYear taxYear, CorporationId id) {
        return superficialGains.getOrDefault(taxYear, Map.of()).getOrDefault(id, Money.ZERO);
    }

    /** Their change to Schedule 6's parts, in dollars. */
    T2Schedule6Parts superficialParts(TaxYear taxYear, CorporationId id) {
        return superficialParts.getOrDefault(taxYear, Map.of()).getOrDefault(id, T2Schedule6Parts.NONE);
    }

    /**
     * Empty where no superficial loss was found for the taxation year since it was filed.
     */
    Optional<SortedMap<LocalDate, Money>> findSuperficialGainsByDay(TaxYear taxYear, CorporationId id) {
        return Optional.ofNullable(
                superficialGainsByDay.getOrDefault(taxYear, Map.of()).get(id));
    }

    void addSuperficialGains(
            TaxYear taxYear, CorporationId id, Money gains, T2Schedule6Parts parts, Map<LocalDate, Money> byDay) {
        superficialGains.computeIfAbsent(taxYear, _ -> new HashMap<>()).merge(id, gains, Money::plus);
        superficialParts.computeIfAbsent(taxYear, _ -> new HashMap<>()).merge(id, parts, T2Schedule6Parts::plus);
        var days = superficialGainsByDay
                .computeIfAbsent(taxYear, _ -> new HashMap<>())
                .computeIfAbsent(id, _ -> new TreeMap<>());
        byDay.forEach((day, gain) -> days.merge(day, gain, Money::plus));
    }

    Reassessments copy() {
        var copy = new Reassessments();
        copy.restore(this);
        return copy;
    }

    void restore(Reassessments from) {
        replace(openingChanges, from.openingChanges);
        replace(superficialGains, from.superficialGains);
        replace(superficialParts, from.superficialParts);
        superficialGainsByDay.clear();
        from.superficialGainsByDay.forEach((taxYear, values) -> {
            var each = new HashMap<CorporationId, SortedMap<LocalDate, Money>>();
            values.forEach((id, byDay) -> each.put(id, new TreeMap<>(byDay)));
            superficialGainsByDay.put(taxYear, each);
        });
    }

    private static <V> void replace(Map<TaxYear, Map<CorporationId, V>> to, Map<TaxYear, Map<CorporationId, V>> from) {
        to.clear();
        from.forEach((taxYear, values) -> to.put(taxYear, new HashMap<>(values)));
    }
}
