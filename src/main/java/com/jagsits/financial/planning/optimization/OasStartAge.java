package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.PensionRules;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import jakarta.validation.constraints.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OasStartAge implements DecisionVariable {

    @NotNull
    @NotBlank
    PersonId personId;

    @NotEmpty
    @Builder.Default
    List<@NotNull @PensionStartAge(LifeEvent.Pension.OAS) Integer> ages = List.of();

    @Override
    public int size() {
        return ages.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        int age = ages.get(choice - 1);
        return variant.withCalendar(c -> {
            var agesByPerson = new LinkedHashMap<>(c.oasStartAges());
            agesByPerson.put(personId, age);
            return c.toBuilder().oasStartAges(agesByPerson).build();
        });
    }

    @Override
    public boolean changesPlan() {
        return false;
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withAges(choice == 0 ? List.of() : List.of(ages.get(choice - 1)));
    }

    /** Every start age the rules allow and the plan's start leaves open, but the plan's own; none once in pay. */
    static Optional<Offer> open(
            PersonId personId, Variant base, Function<Variant, PlanCalendar> calendar, PensionRules rules) {
        var all = OasStartAge.builder()
                .personId(personId)
                .ages(IntStream.rangeClosed(rules.oasEarliestAge(), rules.oasLatestAge())
                        .boxed()
                        .toList())
                .build();
        IntFunction<Variant> plan = choice -> all.apply(base, choice);
        var open = PensionStarts.open(personId, LifeEvent.Pension.OAS, all.size(), plan, calendar);
        if (open.isEmpty()) {
            return Optional.empty();
        }
        var ages = open.stream().map(choice -> all.ages.get(choice - 1)).toList();
        var own = PensionStarts.own(personId, LifeEvent.Pension.OAS, all.size(), plan, calendar).stream()
                .mapToObj(choice -> all.ages.get(choice - 1))
                .toList();
        return Optional.of(Offer.builder()
                .values(all.withAges(ages))
                .own(all.withAges(own))
                .ownAt(own.isEmpty() ? null : Offer.place(ages, own.getFirst()))
                .build());
    }

    @Override
    public List<ValidationError> closedChoices(Variant base, Function<Variant, PlanCalendar> calendar) {
        return PensionStarts.past(personId, LifeEvent.Pension.OAS, size(), choice -> apply(base, choice), calendar);
    }
}
