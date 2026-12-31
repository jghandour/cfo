package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class IncomeEnd implements DecisionVariable {

    @NotNull
    @NotBlank
    IncomeId incomeId;

    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid PlanDate> ends = List.of();

    @Override
    public int size() {
        return ends.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var end = ends.get(choice - 1);
        return variant.withCalendar(c -> {
            var endsByIncome = new LinkedHashMap<>(c.incomeEnds());
            endsByIncome.put(incomeId, end);
            return c.toBuilder().incomeEnds(endsByIncome).build();
        });
    }

    @Override
    public boolean changesPlan() {
        return false;
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withEnds(choice == 0 ? List.of() : List.of(ends.get(choice - 1)));
    }

    /**
     * A dividend income from a corporation in the plan: its person's retirement and death, but its own end (as the
     * plan normalized has it), and but an end on or after the day an earlier death's estate winds its payer up, which
     * the plan refuses (EarlierEstates).
     */
    static Optional<Offer> open(Income income, ProjectionRequest plan, PlanCalendar calendar) {
        if (notPlanDividend(income, plan) || !income.getFrequency().isRecurring()) {
            return Optional.empty();
        }
        var own = calendar.normalized().getIncome(income.getId()).getEnds();
        var events = calendar.events();
        var person = income.getPersonId();
        LocalDate death = events.getDeath(person);
        var windUp = events.findDissolution(income.findPayerId().orElseThrow()).map(LifeEvents.Dissolution::day);
        var offered = Stream.of(
                        PlanDate.Retirement.builder().personId(person).build(),
                        PlanDate.Death.builder().personId(person).build())
                .filter(end -> !end.equals(own))
                .filter(end -> {
                    LocalDate last = end instanceof PlanDate.Retirement ? events.getRetirement(person) : death;
                    LocalDate paid = death.isBefore(last) ? death : last;
                    return windUp.filter(day -> !paid.isBefore(day)).isEmpty();
                })
                .toList();
        if (offered.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Offer.builder()
                .values(IncomeEnd.builder()
                        .incomeId(income.getId())
                        .ends(offered)
                        .build())
                .own(IncomeEnd.builder()
                        .incomeId(income.getId())
                        .ends(List.of(own))
                        .build())
                .build());
    }

    static boolean notPlanDividend(Income income, ProjectionRequest plan) {
        var payer = income.findPayerId();
        return income.getType() != Income.Type.DIVIDEND
                || payer.isEmpty()
                || plan.findTaxpayer(income.getPersonId()).isEmpty()
                || plan.getCorporations().stream().noneMatch(c -> c.getId().equals(payer.get()));
    }
}
