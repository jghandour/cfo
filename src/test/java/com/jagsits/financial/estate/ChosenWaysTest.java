package com.jagsits.financial.estate;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathPolicy.WayOut;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Two estates choosing their ways out, each on the other's (DefaultSharesAtDeathCalculator.chosen), where taking them
 * again round after round never settles: each estate's best way the one the other doesn't take, both starting on the
 * same, so each round both move together.
 */
class ChosenWaysTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");

    private static SharesAtDeath.Outcome outcome;

    @BeforeAll
    static void anOutcome() {
        var request = Json.mapper().readValue("""
                        {"year": 2026,
                         "finalReturns": {"people": [{"dateOfDeath": "2026-06-15", "id": "p1", "name": "Alex", "age": 80}]},
                         "corporations": [{"id": "holdco", "name": "HoldCo", "windUp": {"cash": 1000, "paidUpCapital": 1}}],
                         "holdings": [{"holderId": "p1", "corporationId": "holdco", "sharesAdjustedCostBase": 1}]}
                        """, SharesAtDeathRequest.class);
        var shares = SharesAtDeathTestUtils.calculate(request);
        outcome = shares.deceased().get(ALEX).doubleTax();
    }

    @Test
    void movingTogetherEachKeepsTheWayTheOtherDoesnt() {
        var chosen = DefaultSharesAtDeathCalculator.chosen(
                List.of(ALEX, SAM),
                start(),
                at -> measured(at, (way, other) -> way == other ? 0 : 10),
                WayOut.MOST_TO_HEIRS);

        assertThat(chosen).containsEntry(ALEX, Way.DOUBLE_TAX).containsEntry(SAM, Way.LOSS_CARRY_BACK);
    }

    @Test
    void leastTaxChoosesLowestTaxOnSharesAndBreaksTiesByWayOrder() {
        var outcomes = new EnumMap<Way, SharesAtDeath.Outcome>(Way.class);
        outcomes.put(
                Way.DOUBLE_TAX,
                outcome.toBuilder()
                        .toHeirs(Money.of(100))
                        .taxOnShares(Money.of(50))
                        .build());
        outcomes.put(
                Way.LOSS_CARRY_BACK,
                outcome.toBuilder()
                        .toHeirs(Money.of(90))
                        .taxOnShares(Money.of(20))
                        .build());
        outcomes.put(
                Way.FIFTY_PERCENT_SOLUTION,
                outcome.toBuilder()
                        .toHeirs(Money.of(120))
                        .taxOnShares(Money.of(20))
                        .build());

        assertThat(WayOut.LEAST_TAX.choose(outcomes)).isEqualTo(Way.LOSS_CARRY_BACK);
        assertThat(WayOut.LEAST_TAX.again(outcomes, Way.FIFTY_PERCENT_SOLUTION)).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
        assertThat(WayOut.MOST_TO_ESTATE.choose(outcomes)).isEqualTo(Way.FIFTY_PERCENT_SOLUTION);
    }

    @Test
    void noWaysEachWouldKeepAreRefused() {
        // Alex's best is Sam's way, Sam's best is any but Alex's: no pair keeps both.
        var people = List.of(ALEX, SAM);
        assertThatExceptionOfType(InvalidRequestException.class)
                .isThrownBy(() -> DefaultSharesAtDeathCalculator.chosen(
                        people,
                        start(),
                        at -> {
                            var measured = new LinkedHashMap<PersonId, Map<Way, SharesAtDeath.Outcome>>();
                            measured.put(ALEX, byWay(way -> way == at.get(SAM) ? 10 : 0));
                            measured.put(SAM, byWay(way -> way == at.get(ALEX) ? 0 : 10));
                            return measured;
                        },
                        WayOut.MOST_TO_HEIRS))
                .satisfies(e -> assertThat(e.getErrors())
                        .singleElement()
                        .satisfies(error -> assertThat(error.field()).isEqualTo("holdings")));
    }

    private static Map<PersonId, Way> start() {
        var start = new LinkedHashMap<PersonId, Way>();
        start.put(ALEX, Way.LOSS_CARRY_BACK);
        start.put(SAM, Way.LOSS_CARRY_BACK);
        return start;
    }

    private static Map<PersonId, Map<Way, SharesAtDeath.Outcome>> measured(
            Map<PersonId, Way> at, BiFunction<Way, Way, Integer> toHeirs) {
        var measured = new LinkedHashMap<PersonId, Map<Way, SharesAtDeath.Outcome>>();
        measured.put(ALEX, byWay(way -> toHeirs.apply(way, at.get(SAM))));
        measured.put(SAM, byWay(way -> toHeirs.apply(way, at.get(ALEX))));
        return measured;
    }

    private static Map<Way, SharesAtDeath.Outcome> byWay(Function<Way, Integer> toHeirs) {
        var byWay = new EnumMap<Way, SharesAtDeath.Outcome>(Way.class);
        for (var way : Way.values()) {
            byWay.put(
                    way,
                    outcome.toBuilder().toHeirs(Money.of(toHeirs.apply(way))).build());
        }
        return byWay;
    }
}
