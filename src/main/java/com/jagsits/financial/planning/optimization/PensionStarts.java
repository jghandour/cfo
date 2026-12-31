package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.optimization.DecisionVariable.Variant;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/**
 * A CPP or OAS start age is a search's to choose only until the pension starts: once it's in pay at the plan's start,
 * the age is what the person did.
 */
final class PensionStarts {

    private PensionStarts() {}

    static List<ValidationError> past(
            PersonId id,
            LifeEvent.Pension pension,
            int size,
            IntFunction<Variant> plan,
            Function<Variant, PlanCalendar> calendar) {
        if (inPay(id, pension, plan, calendar)) {
            return List.of(ValidationError.of(
                    "personId", "must name a taxpayer whose " + pension + " isn't in pay at the plan's start"));
        }
        return IntStream.rangeClosed(1, size)
                .filter(choice -> startsBefore(id, pension, plan.apply(choice), calendar))
                .mapToObj(choice -> ValidationError.of(
                        "ages[" + (choice - 1) + "]", "must not start the pension before the plan's start"))
                .toList();
    }

    /**
     * The choices (1 to {@code size}) the plan's start leaves open but the plan's own (which a search always tries);
     * none once the pension is in pay.
     */
    static List<Integer> open(
            PersonId id,
            LifeEvent.Pension pension,
            int size,
            IntFunction<Variant> plan,
            Function<Variant, PlanCalendar> calendar) {
        if (inPay(id, pension, plan, calendar)) {
            return List.of();
        }
        var own = calendar.apply(plan.apply(0)).events().getPensionStart(id, pension);
        return IntStream.rangeClosed(1, size)
                .filter(choice -> {
                    var starts = calendar.apply(plan.apply(choice));
                    return !starts.inPayAtStart(id, pension)
                            && !starts.events().getPensionStart(id, pension).equals(own);
                })
                .boxed()
                .toList();
    }

    /**
     * The choice (1 to {@code size}) that starts the pension when the plan does; none when the plan's start isn't at a
     * birthday (a date, the month after a retirement).
     */
    static OptionalInt own(
            PersonId id,
            LifeEvent.Pension pension,
            int size,
            IntFunction<Variant> plan,
            Function<Variant, PlanCalendar> calendar) {
        var own = calendar.apply(plan.apply(0)).events().getPensionStart(id, pension);
        return IntStream.rangeClosed(1, size)
                .filter(choice -> calendar.apply(plan.apply(choice))
                        .events()
                        .getPensionStart(id, pension)
                        .equals(own))
                .findFirst();
    }

    private static boolean inPay(
            PersonId id,
            LifeEvent.Pension pension,
            IntFunction<Variant> plan,
            Function<Variant, PlanCalendar> calendar) {
        return startsBefore(id, pension, plan.apply(0), calendar);
    }

    private static boolean startsBefore(
            PersonId id, LifeEvent.Pension pension, Variant plan, Function<Variant, PlanCalendar> calendar) {
        return calendar.apply(plan).inPayAtStart(id, pension);
    }
}
