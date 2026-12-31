package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.SharesAtDeathPolicy;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Markets;
import com.jagsits.financial.planning.person.Taxpayer;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * What a run of a plan takes besides the plan: the decisions it makes in place of the plan's rules, its market, its
 * mortality and the law it's taxed under. {@link #PLAN} is the plan as given: its rules, its assumptions every year,
 * its life expectancies, the law as it stands.
 *
 * @param market           the run's market from the plan's assumptions and its start year (a simulation's draws a
 *                         path)
 * @param lifeExpectancies the run's age at death for each taxpayer it draws one for, in place of the plan's (they die
 *                         at the end of that year); the calendar, and every end that follows it, moves with them
 * @param lawChanges       changes to the law its taxes are worked out under (a stress case's)
 * @param plans            what it shares with the other runs it's made with (a search's); none by default
 * @param estateObjective  the objective shares at death chooses its elections by; {@link EstateObjective#MOST_TO_HEIRS}
 *                         for a standalone projection, goal-aligned in an optimization
 */
@Builder(toBuilder = true)
public record RunInputs(
        Decisions decisions,
        Markets market,
        Map<PersonId, Integer> lifeExpectancies,
        LawChanges lawChanges,
        PreparedPlans plans,
        EstateObjective estateObjective) {

    public static final RunInputs PLAN = RunInputs.builder().build();

    public RunInputs {
        requireNonNull(decisions);
        requireNonNull(market);
        lifeExpectancies = unmodifiableMap(new LinkedHashMap<>(lifeExpectancies));
        requireNonNull(lawChanges);
        requireNonNull(plans);
        requireNonNull(estateObjective);
    }

    public static RunInputsBuilder builder() {
        return new RunInputsBuilder()
                .decisions(Decisions.PLAN)
                .market(Markets.ASSUMED)
                .lifeExpectancies(Map.of())
                .lawChanges(LawChanges.NONE)
                .plans(PreparedPlans.NONE)
                .estateObjective(EstateObjective.MOST_TO_HEIRS);
    }

    /** What shares at death optimizes for when choosing a way out and subsidiary routes. */
    public enum EstateObjective {
        MOST_TO_HEIRS,
        MOST_TO_ESTATE,
        LEAST_TAX;

        SharesAtDeathPolicy sharesAtDeathPolicy() {
            return switch (this) {
                case MOST_TO_HEIRS -> SharesAtDeathPolicy.DEFAULT;
                case MOST_TO_ESTATE ->
                    SharesAtDeathPolicy.builder()
                            .wayOut(SharesAtDeathPolicy.WayOut.MOST_TO_ESTATE)
                            .propertyDistributed(SharesAtDeathPolicy.PropertyDistributed.MOST_TO_ESTATE)
                            .build();
                case LEAST_TAX ->
                    SharesAtDeathPolicy.builder()
                            .wayOut(SharesAtDeathPolicy.WayOut.LEAST_TAX)
                            .propertyDistributed(SharesAtDeathPolicy.PropertyDistributed.LEAST_TAX)
                            .build();
            };
        }
    }

    public static RunInputs of(Decisions decisions) {
        return builder().decisions(decisions).build();
    }

    ProjectionRequest withMortality(ProjectionRequest plan) {
        if (lifeExpectancies.isEmpty()) {
            return plan;
        }
        for (var id : lifeExpectancies.keySet()) {
            if (plan.findTaxpayer(id).isEmpty()) {
                throw new IllegalArgumentException("A run's life expectancy for " + id + ", who isn't a taxpayer");
            }
        }
        return plan.withPeople(plan.getPeople().stream()
                .map(p -> switch (p) {
                    case Taxpayer t ->
                        lifeExpectancies.containsKey(t.getId())
                                ? t.withLifeExpectancy(getRequired(lifeExpectancies, t.getId()))
                                : t;
                    case Dependant d -> d;
                })
                .toList());
    }
}
