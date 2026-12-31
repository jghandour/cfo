package com.jagsits.financial.planning.stress;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.stress.validation.CalendarStart;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * AT is a date or an event the calendar alone dates (a taxpayer's retirement, birthday or death, the first or last
 * death, or the January after one), checked by {@link CalendarStart}.
 */
public interface PathStart {

    MarketCase.From getFrom();

    Optional<PlanDate> findAt();

    /** None for a date, the youngest dependant's age or the first or last death. */
    // The validators read it before validation: a person may still be missing.
    @SuppressWarnings("OptionalOfNullableMisuse")
    static Optional<PersonId> personAt(@Nullable PlanDate at) {
        return switch (at) {
            case null -> Optional.empty();
            case PlanDate.Age age -> Optional.ofNullable(age.getPersonId());
            case PlanDate.Retirement retirement -> Optional.ofNullable(retirement.getPersonId());
            case PlanDate.Death death -> Optional.ofNullable(death.getPersonId());
            case PlanDate.YearAfter after -> personAt(after.getEvent());
            case PlanDate.Date _,
                    PlanDate.YoungestDependantAge _,
                    PlanDate.FirstDeath _,
                    PlanDate.LastDeath _,
                    PlanDate.PensionStart _,
                    PlanDate.Conversion _,
                    PlanDate.Closing _,
                    PlanDate.Sale _ -> Optional.empty();
        };
    }

    /**
     * A path's market is made before the plan's other events (pensions' starts, conversions, closings) are worked out.
     */
    @SuppressWarnings("ConstantValue")
    static boolean onCalendar(PlanDate at) {
        return switch (at) {
            case PlanDate.Date _,
                    PlanDate.Age _,
                    PlanDate.Retirement _,
                    PlanDate.Death _,
                    PlanDate.FirstDeath _,
                    PlanDate.LastDeath _ -> true;
            case PlanDate.YearAfter after -> after.getEvent() != null && onCalendar(after.getEvent());
            case PlanDate.YoungestDependantAge _,
                    PlanDate.PensionStart _,
                    PlanDate.Conversion _,
                    PlanDate.Closing _,
                    PlanDate.Sale _ -> false;
        };
    }
}
