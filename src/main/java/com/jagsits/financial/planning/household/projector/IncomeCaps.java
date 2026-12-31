package com.jagsits.financial.planning.household.projector;

import static java.util.Comparator.naturalOrder;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.HouseholdGisCeiling;
import com.jagsits.financial.planning.household.funding.PersonBound;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class IncomeCaps {

    private final Year year;
    private final List<PersonBound> caps;
    private final @Nullable HouseholdGisCeiling gisCeiling;
    private final LifeEvents events;
    private final Function<Taxpayer, Money> incomeSoFar;
    private final Function<Taxpayer, Money> gisIncomeSoFar;
    /**
     * Each person's lowest applicable cap, the same all year: asked for on every draw that could raise their income.
     * Absent until asked; a person no cap applies to maps to null.
     */
    private final Map<PersonId, @Nullable Money> lowest = new HashMap<>();

    private boolean gisChecked;
    private @Nullable Money resolvedGisCeiling;

    Optional<Money> findRoom(Taxpayer person) {
        if (!lowest.containsKey(person.getId())) {
            lowest.put(
                    person.getId(),
                    caps.stream()
                            .filter(cap -> cap.appliesTo(person, year, events))
                            .map(cap -> cap.in(person, year))
                            .min(naturalOrder())
                            .orElse(null));
        }
        return Optional.ofNullable(lowest.get(person.getId()))
                .map(limit -> limit.minus(incomeSoFar.apply(person)).atLeastZero());
    }

    Optional<Money> findGisRoom(List<Taxpayer> people) {
        if (gisCeiling == null || people.isEmpty()) {
            return Optional.empty();
        }
        if (!gisChecked) {
            gisChecked = true;
            resolvedGisCeiling = gisCeiling.appliesIn(year, events) ? gisCeiling.in(year, people, events) : null;
        }
        if (resolvedGisCeiling == null) {
            return Optional.empty();
        }
        Money combined = people.stream().map(gisIncomeSoFar).collect(Money.summing());
        return Optional.of(resolvedGisCeiling.minus(combined).atLeastZero());
    }
}
