package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.Span;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.With;

/**
 * A household-level GIS ceiling resolved for funding: applies in each year whose December 31 falls in {@code span},
 * capping the household's combined GIS-countable income across living spouses.
 */
@With
@Builder(toBuilder = true)
public record HouseholdGisCeiling(Bound bound, Span span) {

    @FunctionalInterface
    public interface Bound {

        /** The ceiling for the year given the living taxpayers and the plan's life events. */
        Money in(Year year, List<Taxpayer> people, LifeEvents events);
    }

    public HouseholdGisCeiling {
        requireNonNull(bound);
        requireNonNull(span);
    }

    public boolean appliesIn(Year year, LifeEvents events) {
        return span.covers(year, events);
    }

    public Money in(Year year, List<Taxpayer> people, LifeEvents events) {
        return bound.in(year, people, events);
    }
}
