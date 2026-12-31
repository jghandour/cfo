package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.IssuedShares;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What each corporation's pays were required to remit for each month of a year (the payroll calculator's, Income Tax
 * Regulations s. 108(1.2)), given to its years of payroll two and one years after with every other corporation's and
 * what ties it to the employer: associated in the employer's taxation year ending in the second calendar year after
 * (that year's association, Associations), or closing with the employer among its shareholders, passing the closing's
 * share facts so the payroll calculator decides s. 88(1) for Reg. 108(1.3)(c).
 */
final class MonthlyWithholding {

    @Builder(toBuilder = true)
    private record Closing(Year year, Shareholdings shares, Map<CorporationId, List<PartyId>> notAtArmsLength) {
        Closing {
            requireNonNull(year);
            requireNonNull(shares);
            notAtArmsLength = Map.copyOf(notAtArmsLength);
        }
    }

    private final Associations associations;
    private final List<CorporationId> order;
    /** Each corporation by its id, for its taxation years. */
    private final Map<CorporationId, Corporation> byId = new HashMap<>();
    /** Each closing corporation's share facts immediately before its closing, for Reg. 108(1.3)(c). */
    private final Map<CorporationId, Closing> closings = new HashMap<>();

    @ByCalendarYear("a payroll's year")
    private final Map<Year, Map<CorporationId, SortedMap<Integer, Money>>> remitted = new HashMap<>();
    /** The two years before the plan: each corporation's own opening figures (its group's, as CRA's statements give). */
    @ByCalendarYear("a payroll's year")
    private final Map<Year, Map<CorporationId, PayrollRequest.PastYear>> opening = new HashMap<>();

    MonthlyWithholding(
            List<Corporation> corporations,
            Year start,
            LifeEvents events,
            Shareholders shareholders,
            Associations associations) {
        this.associations = associations;
        this.order = corporations.stream().map(Corporation::getId).toList();
        corporations.forEach(c -> byId.put(c.getId(), c));
        for (var c : corporations) {
            c.getRemittedBefore()
                    .byYear(start)
                    .forEach((year, past) ->
                            opening.computeIfAbsent(year, _ -> new HashMap<>()).put(c.getId(), past));
        }
        for (var c : corporations) {
            events.findClosing(c.getId()).ifPresent(date -> {
                var shares = IssuedShares.atClosing(c, shareholders, date);
                closings.put(
                        c.getId(),
                        Closing.builder()
                                .year(Year.from(date))
                                .shares(shares)
                                .notAtArmsLength(IssuedShares.notAtArmsLengthAtClosing(shares, associations, date))
                                .build());
            });
        }
    }

    /** @param byCorporation each corporation's year of payroll's amounts required to be remitted, by month */
    void add(Year year, Map<CorporationId, SortedMap<Integer, Money>> byCorporation) {
        remitted.put(year, Map.copyOf(byCorporation));
    }

    /**
     * The second calendar year before the year: its own amounts by month, with every other corporation's, or its
     * opening figures; none for neither. Its associates are those in its taxation year ending in the year (Reg.
     * 108(1.2): "in a taxation year of the employer ending in the second calendar year following the particular
     * year").
     */
    Optional<PayrollRequest.PastYear> findSecondYearBefore(Year year, CorporationId id) {
        return find(year.minusYears(2), id, () -> associations.associatesOf(id, taxYearEndingIn(id, year)));
    }

    /**
     * The calendar year before, as findSecondYearBefore, its associates those of its taxation year ending next year as
     * known while the year is worked out (next year's values aren't known yet: Associations.nextYearAssociatesOf).
     */
    Optional<PayrollRequest.PastYear> findFirstYearBefore(Year year, CorporationId id) {
        return find(year.minusYears(1), id, () -> associations.nextYearAssociatesOf(id, taxYearEndingIn(id, year)));
    }

    private TaxYear taxYearEndingIn(CorporationId id, Year year) {
        return getRequired(byId, id).taxYearEndingIn(year);
    }

    private Optional<PayrollRequest.PastYear> find(
            Year past, CorporationId id, Supplier<List<CorporationId>> associatedInSecondYearAfter) {
        if (remitted.containsKey(past)) {
            return Optional.of(pastYear(past, id, associatedInSecondYearAfter.get()));
        }
        return Optional.ofNullable(opening.getOrDefault(past, Map.of()).get(id));
    }

    private PayrollRequest.PastYear pastYear(Year year, CorporationId id, List<CorporationId> associates) {
        var byCorporation = getRequired(remitted, year);
        var otherEmployers = new ArrayList<PayrollRequest.OtherEmployer>();
        for (var other : order) {
            var amounts = byCorporation.get(other);
            if (other.equals(id) || amounts == null || amounts.isEmpty()) {
                continue;
            }
            otherEmployers.add(PayrollRequest.OtherEmployer.builder()
                    .remitted(amounts)
                    .associatedInSecondYearAfter(associates.contains(other))
                    .woundUp(woundUp(other, id))
                    .build());
        }
        return PayrollRequest.PastYear.builder()
                .remitted(byCorporation.getOrDefault(id, Collections.emptySortedMap()))
                .otherEmployers(otherEmployers)
                .build();
    }

    private PayrollRequest.@Nullable WoundUp woundUp(CorporationId other, CorporationId employer) {
        var closing = closings.get(other);
        if (closing == null) {
            return null;
        }
        var shares = closing.shares();
        if (shares.getShareClasses().isEmpty()
                || shares.getShareholders().stream()
                        .noneMatch(h -> h.getHolderId().equals(employer))) {
            return null;
        }
        return PayrollRequest.WoundUp.builder()
                .year(closing.year())
                .employerId(employer)
                .shareClasses(shares.getShareClasses())
                .shareholders(shares.getShareholders())
                .notAtArmsLengthPersons(closing.notAtArmsLength().getOrDefault(employer, List.of()))
                .build();
    }

    Snapshot snapshot() {
        return new Snapshot(new HashMap<>(remitted));
    }

    void restore(Snapshot snapshot) {
        remitted.clear();
        remitted.putAll(snapshot.remitted);
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        @ByCalendarYear("a payroll's year")
        private final Map<Year, Map<CorporationId, SortedMap<Integer, Money>>> remitted;
    }
}
