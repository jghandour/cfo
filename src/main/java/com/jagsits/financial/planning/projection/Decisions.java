package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.Drawdown;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Answers a projection takes in place of the plan's own, so a search tries a choice as the same plan with another
 * answer: when the calendar's events fall ({@link Calendar}) and a year's pension split; and expenses a search adds to
 * the plan's budget (the highest spending's extra), each starting on a date, which a run projects on its own so the
 * plan's preparation is shared. Whatever isn't answered here follows the plan ({@link #PLAN} answers nothing and adds
 * nothing).
 */
@Builder(toBuilder = true)
public record Decisions(
        Calendar calendar,
        Map<Year, PensionSplitting> pensionSplits,
        List<Expense> addedExpenses,
        Drawdown.@Nullable Split drawdownSplit) {

    public static final Decisions PLAN = Decisions.builder().build();

    public Decisions {
        requireNonNull(calendar);
        pensionSplits = unmodifiableMap(new LinkedHashMap<>(pensionSplits));
        addedExpenses = List.copyOf(addedExpenses);
    }

    static DecisionsBuilder builder() {
        return new DecisionsBuilder()
                .calendar(Calendar.PLAN)
                .pensionSplits(Map.of())
                .addedExpenses(List.of());
    }

    /**
     * The plan as entered with the calendar's answers in place of its own: what's projected in its place (a search's
     * stress runs), and what says which defaults normalizing it fills in.
     */
    public ProjectionRequest decided(ProjectionRequest entered) {
        var decided = calendar.decided(entered);
        return drawdownSplit == null
                ? decided
                : decided.withDrawdown(decided.getDrawdown().withSplit(drawdownSplit));
    }

    Normalized<ProjectionRequest> decided(Normalized<ProjectionRequest> normalized) {
        return normalized.toBuilder()
                .value(calendar.decided(normalized.value()))
                .build();
    }

    PensionSplitting pensionSplitting(Year year, PensionSplitting plan) {
        return pensionSplits.getOrDefault(year, plan);
    }

    /**
     * When the calendar's choices fall, in place of the plan's: a taxpayer's CPP or OAS start age and retirement date,
     * an income's end. A run works out its calendar from the plan with them, so what follows (pay ending, a pension's
     * amount, a stress case's path) moves with them, and the plan is normalized and validated once for them all.
     */
    @Builder(toBuilder = true)
    public record Calendar(
            Map<PersonId, Integer> cppStartAges,
            Map<PersonId, Integer> oasStartAges,
            Map<PersonId, LocalDate> retirementDates,
            Map<IncomeId, PlanDate> incomeEnds) {

        public static final Calendar PLAN = Calendar.builder().build();

        public static CalendarBuilder builder() {
            return new CalendarBuilder()
                    .cppStartAges(Map.of())
                    .oasStartAges(Map.of())
                    .retirementDates(Map.of())
                    .incomeEnds(Map.of());
        }

        public Calendar {
            cppStartAges = unmodifiableMap(new LinkedHashMap<>(cppStartAges));
            oasStartAges = unmodifiableMap(new LinkedHashMap<>(oasStartAges));
            retirementDates = unmodifiableMap(new LinkedHashMap<>(retirementDates));
            incomeEnds = unmodifiableMap(new LinkedHashMap<>(incomeEnds));
        }

        private ProjectionRequest decided(ProjectionRequest plan) {
            if (equals(PLAN)) {
                return plan;
            }
            return plan.withPeople(plan.getPeople().stream()
                            .map(p -> switch (p) {
                                case Taxpayer t -> decided(t);
                                case Dependant d -> d;
                            })
                            .toList())
                    .withIncomes(plan.getIncomes().stream()
                            .map(i -> incomeEnds.containsKey(i.getId())
                                    ? i.toBuilder()
                                            .ends(getRequired(incomeEnds, i.getId()))
                                            .build()
                                    : i)
                            .toList());
        }

        private Taxpayer decided(Taxpayer taxpayer) {
            var id = taxpayer.getId();
            var decided = taxpayer.withRetirementDate(retirementDates.getOrDefault(id, taxpayer.getRetirementDate()));
            if (cppStartAges.containsKey(id)) {
                int age = getRequired(cppStartAges, id);
                decided = decided.withCpp(taxpayer.findCpp()
                        .map(cpp -> cpp.toBuilder().starts(age(id, age)).build())
                        .orElse(null));
            }
            if (oasStartAges.containsKey(id)) {
                int age = getRequired(oasStartAges, id);
                decided = decided.withOas(taxpayer.findOas()
                        .map(oas -> oas.withStarts(age(id, age)))
                        .orElse(null));
            }
            return decided;
        }

        private static PlanDate age(PersonId id, int age) {
            return PlanDate.Age.builder().personId(id).age(age).build();
        }
    }
}
