package com.jagsits.financial.planning.household.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.Span;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * One bound of an {@code IncomeTarget} resolved for funding, as a person's and a span's. Alone it is also the
 * ceiling's and the RRSP deduction's floor, which have no fill.
 *
 * @param personId null: everyone
 * @param span it applies in each year whose December 31 falls in it
 */
@With
@Builder(toBuilder = true)
public record PersonBound(@Nullable PersonId personId, IncomeBound bound, Span span) {

    public PersonBound {
        requireNonNull(bound);
        requireNonNull(span);
    }

    public static PersonBoundBuilder builder() {
        return new PersonBoundBuilder().span(Span.OPEN);
    }

    public boolean appliesTo(Taxpayer person, Year year, LifeEvents events) {
        return (personId == null || personId.equals(person.getId())) && span.covers(year, events);
    }

    public Money in(Taxpayer person, Year year) {
        return bound.in(person, year);
    }
}
